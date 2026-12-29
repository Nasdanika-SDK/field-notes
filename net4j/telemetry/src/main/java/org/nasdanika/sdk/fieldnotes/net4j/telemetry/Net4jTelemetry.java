package org.nasdanika.sdk.fieldnotes.net4j.telemetry;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.net.URI;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;

import org.eclipse.net4j.channel.IChannel;
import org.eclipse.net4j.connector.IConnector;
import org.eclipse.net4j.signal.RequestWithConfirmation;
import org.eclipse.net4j.signal.Signal;
import org.eclipse.net4j.signal.SignalActor;
import org.eclipse.net4j.signal.SignalFinishedEvent;
import org.eclipse.net4j.signal.SignalProtocol;
import org.eclipse.net4j.signal.SignalScheduledEvent;
import org.eclipse.net4j.util.concurrent.ExecutorServiceFactory;
import org.eclipse.net4j.util.container.ContainerEventAdapter;
import org.eclipse.net4j.util.container.IContainer;
import org.eclipse.net4j.util.container.IElementProcessor;
import org.eclipse.net4j.util.container.IManagedContainer;
import org.eclipse.net4j.util.event.IEvent;
import org.eclipse.net4j.util.event.IListener;
import org.eclipse.net4j.util.io.IStreamWrapper;
import org.eclipse.net4j.util.lifecycle.ILifecycle;
import org.eclipse.net4j.util.lifecycle.LifecycleUtil;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import io.opentelemetry.api.metrics.DoubleHistogram;
import io.opentelemetry.api.metrics.Meter;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanBuilder;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.TextMapGetter;

/**
 * OpenTelemetry for Net4j signals, and so for every protocol built on them, CDO's included: a span
 * and a duration for each signal on both sides, and the trace context carried from the side that
 * sends a signal to the side that receives it.
 * <p>
 * It uses Net4j's public extension points only and needs nothing from the protocols. It is an
 * {@link IElementProcessor}, installed in a container before its acceptors and connectors are
 * created:
 *
 * <pre>Net4jTelemetry.install(container, openTelemetry);</pre>
 *
 * <h2>How it works</h2>
 *
 * <ul>
 * <li>{@link SignalScheduledEvent} of a signal being sent starts a span and makes it current. It is
 * fired on the thread that sends the signal.</li>
 * <li>An {@link IStreamWrapper} writes the trace context before the body of the signal, and on the
 * other side reads it, starts a span with that parent and makes it current. The scheduled event is
 * not used there: Net4j fires it on the thread that reads the connection, not on the one that runs
 * the signal.</li>
 * <li>{@link SignalFinishedEvent} ends the span on both sides. It is fired on the thread that ran
 * the signal, with the exception if it failed.</li>
 * </ul>
 *
 * Responses carry nothing: the side that sent the signal has its span already.
 *
 * <h2>Compatibility</h2>
 *
 * The receiving side recognizes the trace context by its first four bytes and accepts signals
 * without it. A side that does not know the trace context would read it as the body, so the side that
 * accepts a connection sends it only to a peer that has sent one. That serves clients without
 * telemetry. The side that connects begins the conversation and has to be told: with a server that has
 * no telemetry, install it without propagation.
 */
public final class Net4jTelemetry implements IElementProcessor {

	private static final String SCOPE = "org.nasdanika.sdk.fieldnotes.net4j.telemetry";

	static final AttributeKey<String> RPC_SYSTEM_NAME = AttributeKey.stringKey("rpc.system.name");
	static final AttributeKey<String> RPC_METHOD = AttributeKey.stringKey("rpc.method");
	static final AttributeKey<String> SERVER_ADDRESS = AttributeKey.stringKey("server.address");
	static final AttributeKey<Long> SERVER_PORT = AttributeKey.longKey("server.port");
	static final AttributeKey<String> ERROR_TYPE = AttributeKey.stringKey("error.type");

	/**
	 * The first four bytes of a signal that carries a trace context. A body that starts with the same
	 * four bytes and comes from a peer without telemetry would be misread. A header in the protocol
	 * itself would not have this weakness.
	 */
	private static final byte[] MAGIC = { (byte) 0xCD, 'O', 'T', 'L' };

	/** What a signal is to its receiver, the byte after {@link #MAGIC}. */
	private enum Kind {
		/** The sender waits for a response */
		CALL,
		/** The sender does not wait, as with a notification */
		ONE_WAY,
		/** Net4j's own, such as a timeout or a progress report: no span */
		HOUSEKEEPING
	}

	private static final List<Double> DURATION_BUCKETS = List.of(
			0.005, 0.01, 0.025, 0.05, 0.075, 0.1, 0.25, 0.5, 0.75, 1.0, 2.5, 5.0, 7.5, 10.0);

	private final OpenTelemetry openTelemetry;
	private final boolean propagation;
	private final Tracer tracer;
	private final DoubleHistogram clientDuration;
	private final DoubleHistogram serverDuration;

	/**
	 * The signals the current thread is running, the innermost first. A signal can be sent while
	 * another one is being handled: a commit notification is, on the thread that commits.
	 */
	private final ThreadLocal<Deque<Call>> calls = ThreadLocal.withInitial(ArrayDeque::new);

	/**
	 * @param propagation Whether to send the trace context to servers. False for servers without
	 * telemetry, which cannot read it
	 */
	public Net4jTelemetry(OpenTelemetry openTelemetry, boolean propagation) {
		this.openTelemetry = openTelemetry;
		this.propagation = propagation;
		this.tracer = openTelemetry.getTracer(SCOPE);
		Meter meter = openTelemetry.getMeter(SCOPE);
		this.clientDuration = duration(meter, "rpc.client.call.duration", "Measures the duration of an outgoing Remote Procedure Call (RPC).");
		this.serverDuration = duration(meter, "rpc.server.call.duration", "Measures the duration of an incoming Remote Procedure Call (RPC).");
	}

	private static DoubleHistogram duration(Meter meter, String name, String description) {
		return meter.histogramBuilder(name)
			.setUnit("s")
			.setDescription(description)
			.setExplicitBucketBoundariesAdvice(DURATION_BUCKETS)
			.build();
	}

	/**
	 * Adds telemetry to the protocols, connectors and executors that the container creates from now
	 * on. Call it after the container is initialized and before the first acceptor or connector.
	 */
	public static Net4jTelemetry install(IManagedContainer container, OpenTelemetry openTelemetry) {
		return install(container, openTelemetry, true);
	}

	/**
	 * @param propagation Whether to send the trace context to servers. False for servers without
	 * telemetry, which cannot read it
	 */
	public static Net4jTelemetry install(
			IManagedContainer container, OpenTelemetry openTelemetry, boolean propagation) {
		Net4jTelemetry telemetry = new Net4jTelemetry(openTelemetry, propagation);
		container.addPostProcessor(telemetry);
		return telemetry;
	}

	// tag::install[]
	@Override
	public Object process(
			IManagedContainer container, String productGroup, String factoryType, String description,
			Object element) {
		if (element instanceof SignalProtocol<?> protocol) {
			instrument(protocol); // <1>
		} else if (element instanceof IConnector connector) {
			connector.addListener(new ContainerEventAdapter<IChannel>() { // <2>
				@Override
				protected void onAdded(IContainer<IChannel> connector, IChannel channel) {
					if (channel.getReceiveHandler() instanceof SignalProtocol<?> protocol) {
						instrument(protocol);
					}
				}
			});
		} else if (ExecutorServiceFactory.PRODUCT_GROUP.equals(productGroup)
				&& element instanceof ExecutorService executor) {
			return propagating(executor); // <3>
		}
		return element;
	}

	private void instrument(SignalProtocol<?> protocol) {
		SignalListener listener = new SignalListener();
		if (protocol.addUniqueListener(listener)) { // <4>
			protocol.addStreamWrapper(new ContextWrapper(protocol));
		}
	}
	// end::install[]

	/**
	 * An executor that runs a task with the context that was current when the task was submitted, so
	 * that {@link RequestWithConfirmation#sendAsync()} has the caller's span for its parent.
	 */
	private static ExecutorService propagating(ExecutorService executor) {
		return LifecycleUtil.delegateLifecycle(
				Net4jTelemetry.class.getClassLoader(),
				Context.taskWrapping(executor),
				ExecutorService.class,
				(ILifecycle) executor);
	}

	/** A signal that the current thread is running. */
	private static final class Call {

		/** The signal, for one this side sends. Null for one it received. */
		final SignalActor sent;
		final Kind kind;
		final Span span;
		final Scope scope;
		final long start = System.nanoTime();

		Call(SignalActor sent, Kind kind, Span span, Context context) {
			this.sent = sent;
			this.kind = kind;
			this.span = span;
			this.scope = context.makeCurrent();
		}

	}

	private static Kind kind(SignalActor sent) {
		if (sent.getID() < 0 && sent.getID() != SignalProtocol.SIGNAL_ENTITY) {
			return Kind.HOUSEKEEPING;
		}
		return sent instanceof RequestWithConfirmation<?> ? Kind.CALL : Kind.ONE_WAY;
	}

	// tag::listener[]
	private final class SignalListener implements IListener {

		@Override
		public void notifyEvent(IEvent event) {
			if (event instanceof SignalScheduledEvent<?> scheduled
					&& scheduled.getSignal() instanceof SignalActor sent) {
				Kind kind = kind(sent);
				Context context = Context.current();
				Span span = Span.getInvalid();
				if (kind != Kind.HOUSEKEEPING) {
					SpanBuilder builder = tracer.spanBuilder(method(sent)) // <1>
						.setSpanKind(kind == Kind.CALL ? SpanKind.CLIENT : SpanKind.PRODUCER)
						.setAttribute(RPC_SYSTEM_NAME, "net4j")
						.setAttribute(RPC_METHOD, method(sent));
					server(sent.getProtocol(), builder);
					span = builder.startSpan();
					context = context.with(span);
				}
				calls.get().push(new Call(sent, kind, span, context));
			} else if (event instanceof SignalFinishedEvent<?> finished) {
				Call call = calls.get().peek();
				SignalActor sent = finished.getSignal() instanceof SignalActor actor ? actor : null;
				if (call != null && call.sent == sent) { // <2>
					calls.get().pop();
					finish(call, finished.getSignal(), finished.getException());
				}
			}
		}

		// Listeners are compared to add telemetry to a protocol once
		@Override
		public boolean equals(Object obj) {
			return obj instanceof SignalListener other && other.telemetry() == telemetry();
		}

		@Override
		public int hashCode() {
			return telemetry().hashCode();
		}

		private Net4jTelemetry telemetry() {
			return Net4jTelemetry.this;
		}

	}
	// end::listener[]

	private void finish(Call call, Signal signal, Exception exception) {
		call.scope.close();
		if (call.kind == Kind.HOUSEKEEPING) {
			return;
		}
		AttributesBuilder attributes = Attributes.builder().put(RPC_SYSTEM_NAME, "net4j").put(RPC_METHOD, method(signal));
		if (exception != null) {
			attributes.put(ERROR_TYPE, exception.getClass().getName());
			call.span.recordException(exception);
			call.span.setStatus(StatusCode.ERROR);
		}
		if (call.sent == null) {
			call.span.updateName(method(signal)); // Known only now: a stream wrapper is not given the signal
		}
		call.span.setAllAttributes(attributes.build());
		call.span.end();
		if (call.kind == Kind.CALL) {
			double seconds = (System.nanoTime() - call.start) / 1e9;
			(call.sent == null ? serverDuration : clientDuration).record(seconds, attributes.build(), Context.root().with(call.span));
		}
	}

	/**
	 * The protocol and the signal, the same on both sides: Net4j names a signal after its class, and
	 * the classes come in pairs, such as CommitTransactionRequest and CommitTransactionIndication.
	 */
	private static String method(Signal signal) {
		String name = signal.getName();
		name = name.substring(name.lastIndexOf('.') + 1); // A nested class is named with its enclosing one
		return signal.getProtocol().getType() + "/" + name.replaceFirst("(Request|Indication)$", "");
	}

	private static void server(SignalProtocol<?> protocol, SpanBuilder builder) {
		IChannel channel = protocol.getChannel();
		if (protocol.isClient() && channel != null && channel.getMultiplexer() instanceof IConnector connector && connector.getURL() != null) {
			URI uri = URI.create(connector.getURL());
			builder.setAttribute(SERVER_ADDRESS, uri.getHost() == null ? uri.getAuthority() : uri.getHost());
			if (uri.getPort() > 0) {
				builder.setAttribute(SERVER_PORT, uri.getPort());
			}
		}
	}

	private static final TextMapGetter<Map<String, String>> GETTER = new TextMapGetter<>() {

		@Override
		public Iterable<String> keys(Map<String, String> carrier) {
			return carrier.keySet();
		}

		@Override
		public String get(Map<String, String> carrier, String key) {
			return carrier == null ? null : carrier.get(key);
		}

	};

	// tag::wrapper[]
	private final class ContextWrapper implements IStreamWrapper {

		private final SignalProtocol<?> protocol;
		private volatile boolean received;

		ContextWrapper(SignalProtocol<?> protocol) {
			this.protocol = protocol;
		}

		@Override
		public OutputStream wrapOutputStream(OutputStream out) throws IOException {
			Call call = calls.get().peek();
			if (call != null && call.sent != null && understood()) { // <1>
				Map<String, String> headers = new HashMap<>();
				openTelemetry.getPropagators().getTextMapPropagator()
					.inject(Context.current(), headers, Map::put);
				DataOutputStream data = new DataOutputStream(out);
				data.write(MAGIC);
				data.writeByte(call.kind.ordinal());
				data.writeByte(headers.size());
				for (Map.Entry<String, String> header : headers.entrySet()) {
					data.writeUTF(header.getKey());
					data.writeUTF(header.getValue());
				}
			}
			return out;
		}

		/** A client begins the conversation, so it cannot know. A server has heard from its client. */
		private boolean understood() {
			return received || protocol.isClient() && propagation; // <2>
		}

		@Override
		public InputStream wrapInputStream(InputStream in) throws IOException {
			Call call = calls.get().peek();
			if (call != null && call.sent != null) { // <3>
				return in;
			}
			PushbackInputStream body = new PushbackInputStream(in, MAGIC.length);
			byte[] start = body.readNBytes(MAGIC.length);
			Kind kind = Kind.CALL;
			Map<String, String> headers = new HashMap<>();
			if (Arrays.equals(start, MAGIC)) {
				received = true;
				DataInputStream data = new DataInputStream(body);
				kind = Kind.values()[data.readByte()];
				for (int count = data.readByte(); count > 0; --count) {
					headers.put(data.readUTF(), data.readUTF());
				}
			} else {
				body.unread(start); // <4>
			}
			Context context = openTelemetry.getPropagators().getTextMapPropagator()
				.extract(Context.root(), headers, GETTER); // <5>
			Span span = Span.getInvalid();
			if (kind != Kind.HOUSEKEEPING) {
				span = tracer.spanBuilder(protocol.getType())
					.setParent(context)
					.setSpanKind(kind == Kind.CALL ? SpanKind.SERVER : SpanKind.CONSUMER)
					.setAttribute(RPC_SYSTEM_NAME, "net4j")
					.startSpan();
				context = context.with(span);
			}
			calls.get().push(new Call(null, kind, span, context));
			return body;
		}

		@Override
		public void finishInputStream(InputStream in) {}

		@Override
		public void finishOutputStream(OutputStream out) {}

	}
	// end::wrapper[]

}
