package org.nasdanika.sdk.fieldnotes.net4j.signals;

import java.util.concurrent.Flow;
import java.util.function.Supplier;

import org.eclipse.net4j.connector.IConnector;
import org.eclipse.net4j.signal.Indication;
import org.eclipse.net4j.signal.Request;
import org.eclipse.net4j.signal.SignalProtocol;
import org.eclipse.net4j.signal.SignalReactor;
import org.eclipse.net4j.util.concurrent.OrderedExecution;
import org.eclipse.net4j.util.io.ExtendedDataInputStream;
import org.eclipse.net4j.util.io.ExtendedDataOutputStream;
import org.eclipse.spi.net4j.ServerProtocolFactory;

/**
 * A publisher on one side of a connection with its subscriber on the other. A subscription is a
 * channel, so a connection carries many. The subscriber's demand goes over the wire, and the
 * publisher sends only what was requested.
 */
final class RemoteFlow {

	static final String PROTOCOL = "flow";

	private static final short REQUEST = 1;
	private static final short CANCEL = 2;
	private static final short NEXT = 3;
	private static final short COMPLETE = 4;
	private static final short ERROR = 5;

	private RemoteFlow() {}

	// tag::flow[]
	/** The client's side: a publisher whose items come from the server. */
	static Flow.Publisher<String> publisher(IConnector connector) {
		return subscriber -> {
			FlowProtocol protocol = new FlowProtocol() {
				@Override
				void on(short signalID, String value) { // <1>
					switch (signalID) {
						case NEXT -> subscriber.onNext(value);
						case COMPLETE -> subscriber.onComplete();
						case ERROR -> subscriber.onError(new IllegalStateException(value));
						default -> throw new IllegalArgumentException("Unexpected signal: " + signalID);
					}
				}
			};
			protocol.open(connector); // <2>
			subscriber.onSubscribe(new Flow.Subscription() {

				@Override
				public void request(long n) {
					protocol.tell(REQUEST, Long.toString(n)); // <3>
				}

				@Override
				public void cancel() {
					protocol.tell(CANCEL, "");
				}

			});
		};
	}

	/** The server's side: a subscriber that sends what it gets to the client. */
	private static final class ServerProtocol extends FlowProtocol implements Flow.Subscriber<String> {

		private final Flow.Publisher<String> source;
		private Flow.Subscription subscription;

		ServerProtocol(Flow.Publisher<String> source) {
			this.source = source;
		}

		@Override
		void on(short signalID, String value) {
			if (subscription == null) {
				source.subscribe(this);
			}
			switch (signalID) {
				case REQUEST -> subscription.request(Long.parseLong(value)); // <4>
				case CANCEL -> subscription.cancel();
				default -> throw new IllegalArgumentException("Unexpected signal: " + signalID);
			}
		}

		@Override
		public void onSubscribe(Flow.Subscription subscription) {
			this.subscription = subscription;
		}

		@Override
		public void onNext(String item) {
			tell(NEXT, item);
		}

		@Override
		public void onError(Throwable error) {
			tell(ERROR, String.valueOf(error.getMessage()));
		}

		@Override
		public void onComplete() {
			tell(COMPLETE, "");
		}

	}
	// end::flow[]

	/** One-way signals with a string, handled in the order they were sent. */
	private abstract static class FlowProtocol extends SignalProtocol<Object> {

		FlowProtocol() {
			super(PROTOCOL);
		}

		abstract void on(short signalID, String value);

		void tell(short signalID, String value) {
			try {
				new Request(this, signalID) {
					@Override
					protected void requesting(ExtendedDataOutputStream out) throws Exception {
						out.writeString(value);
					}
				}.sendAsync();
			} catch (Exception e) {
				throw new IllegalStateException("Cannot send signal " + signalID, e);
			}
		}

		@Override
		protected SignalReactor createSignalReactor(short signalID) {
			return new Handler(this, signalID);
		}

		private final class Handler extends Indication implements OrderedExecution {

			Handler(SignalProtocol<?> protocol, short signalID) {
				super(protocol, signalID);
			}

			@Override
			public Object getExecutionOrderKey() {
				return PROTOCOL;
			}

			@Override
			protected void indicating(ExtendedDataInputStream in) throws Exception {
				on(getID(), in.readString());
			}

		}

	}

	static ServerProtocolFactory factory(Supplier<Flow.Publisher<String>> source) {
		return new ServerProtocolFactory(PROTOCOL) {
			@Override
			public Object create(String description) {
				return new ServerProtocol(source.get());
			}
		};
	}

}
