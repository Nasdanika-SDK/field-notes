package org.nasdanika.sdk.fieldnotes.net4j.signals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.eclipse.net4j.Net4jUtil;
import org.eclipse.net4j.acceptor.IAcceptor;
import org.eclipse.net4j.connector.IConnector;
import org.eclipse.net4j.signal.Indication;
import org.eclipse.net4j.signal.IndicationWithResponse;
import org.eclipse.net4j.signal.RemoteException;
import org.eclipse.net4j.signal.Request;
import org.eclipse.net4j.signal.RequestWithConfirmation;
import org.eclipse.net4j.signal.SignalProtocol;
import org.eclipse.net4j.signal.SignalReactor;
import org.eclipse.net4j.tcp.ITCPAcceptor;
import org.eclipse.net4j.tcp.TCPUtil;
import org.eclipse.net4j.util.concurrent.OrderedExecution;
import org.eclipse.net4j.util.container.ContainerUtil;
import org.eclipse.net4j.util.container.IManagedContainer;
import org.eclipse.net4j.util.io.ExtendedDataInputStream;
import org.eclipse.net4j.util.io.ExtendedDataOutputStream;
import org.eclipse.spi.net4j.ServerProtocolFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.nasdanika.sdk.fieldnotes.net4j.signals.Counting.ClientProtocol;
import org.nasdanika.sdk.fieldnotes.net4j.signals.Counting.ServerProtocol;
import org.nasdanika.sdk.fieldnotes.support.TestedWith;

import io.opentelemetry.api.OpenTelemetry;

/**
 * The evidence for the note: calls and notifications over one connection, what blocks what, the
 * order of signals, and whether a sender waits for a slow receiver.
 */
@Timeout(60)
class SignalsTests {

	private IManagedContainer server;
	private IManagedContainer client;

	@BeforeEach
	void start() {
		server = ContainerUtil.createInitializedContainer();
		client = ContainerUtil.createInitializedContainer();
	}

	@AfterEach
	void stop() {
		client.deactivate();
		server.deactivate();
	}

	private IConnector connect() {
		ITCPAcceptor acceptor = TCPUtil.getAcceptor(server, "localhost:0");
		return TCPUtil.getConnector(client, "localhost:" + acceptor.getBoundPort());
	}

	// tag::connect[]
	@ParameterizedTest
	@ValueSource(strings = { "jvm", "tcp" })
	void callAndNotification(String transport) throws Exception {
		IManagedContainer server = ContainerUtil.createInitializedContainer(); // <1>
		IManagedContainer client = ContainerUtil.createInitializedContainer();
		try {
			server.registerFactory(new ServerProtocol.Factory()); // <2>
			String address = transport.equals("tcp") ? "localhost:0" : "note";
			IAcceptor acceptor = Net4jUtil.getAcceptor(server, transport, address);
			if (acceptor instanceof ITCPAcceptor tcp) {
				address = "localhost:" + tcp.getBoundPort(); // <3>
			}

			IConnector connector = Net4jUtil.getConnector(client, transport, address);
			ClientProtocol protocol = new ClientProtocol();
			protocol.open(connector); // <4>

			assertThat(protocol.square(12)).isEqualTo(144);
			assertThat(protocol.squared.poll(10, TimeUnit.SECONDS)).isEqualTo(12); // <5>
		} finally {
			client.deactivate();
			server.deactivate();
		}
	}
	// end::connect[]

	// tag::failure[]
	@Test
	void aFailureOnTheServer() throws Exception {
		server.registerFactory(new ServerProtocol.Factory());
		ClientProtocol protocol = new ClientProtocol();
		protocol.open(connect());
		assertThatThrownBy(() -> protocol.square(1_000_000))
			.isInstanceOf(RemoteException.class)
			.hasMessage("integer overflow")
			.hasNoCause(); // <1>
		assertThat(protocol.square(12)).isEqualTo(144); // <2>

		protocol.setTrustingPeer(true); // <3>
		assertThatThrownBy(() -> protocol.square(1_000_000))
			.cause()
			.isInstanceOf(ArithmeticException.class);
	}
	// end::failure[]

	/** A protocol whose server is given by a test: what to do with a signal. */
	interface Handler {
		void handle(short signalID, InputStream in) throws Exception;
	}

	static class TestProtocol extends SignalProtocol<Object> {

		private final Handler handler;
		private final boolean ordered;

		TestProtocol(Handler handler, boolean ordered) {
			super("test");
			this.handler = handler;
			this.ordered = ordered;
		}

		@Override
		protected SignalReactor createSignalReactor(short signalID) {
			if (signalID < 0) {
				return super.createSignalReactor(signalID);
			}
			if (signalID >= 100) {
				return ordered ? new OrderedNotification(this, signalID) : new Notification(this, signalID);
			}
			return new IndicationWithResponse(this, signalID) {

				@Override
				protected void indicating(ExtendedDataInputStream in) throws Exception {
					handler.handle(signalID, in);
				}

				@Override
				protected void responding(ExtendedDataOutputStream out) throws Exception {
					out.writeBoolean(true);
				}

			};
		}

		class Notification extends Indication {

			Notification(SignalProtocol<?> protocol, short signalID) {
				super(protocol, signalID);
			}

			@Override
			protected void indicating(ExtendedDataInputStream in) throws Exception {
				handler.handle(getID(), in);
			}

		}

		// tag::ordered[]
		class OrderedNotification extends Notification implements OrderedExecution {

			OrderedNotification(SignalProtocol<?> protocol, short signalID) {
				super(protocol, signalID);
			}

			@Override
			public Object getExecutionOrderKey() { // <1>
				return "notifications";
			}

		}
		// end::ordered[]

		static ServerProtocolFactory factory(Handler handler, boolean ordered) {
			return new ServerProtocolFactory("test") {
				@Override
				public Object create(String description) {
					return new TestProtocol(handler, ordered);
				}
			};
		}

	}

	interface Body {
		void write(ExtendedDataOutputStream out) throws Exception;
	}

	static RequestWithConfirmation<Boolean> call(SignalProtocol<?> protocol, int signalID, Body body) {
		return new RequestWithConfirmation<>(protocol, (short) signalID) {

			@Override
			protected void requesting(ExtendedDataOutputStream out) throws Exception {
				body.write(out);
			}

			@Override
			protected Boolean confirming(ExtendedDataInputStream in) throws Exception {
				return in.readBoolean();
			}

		};
	}

	static void tell(SignalProtocol<?> protocol, int signalID) throws Exception {
		new Request(protocol, (short) signalID) {
			@Override
			protected void requesting(ExtendedDataOutputStream out) throws Exception {
				out.writeShort(signalID);
			}
		}.sendAsync();
	}

	// tag::multiplexing[]
	@Test
	void aSlowCallBlocksNothing() throws Exception {
		CountDownLatch fastDone = new CountDownLatch(1);
		server.registerFactory(TestProtocol.factory((signalID, in) -> {
			if (signalID == 1) {
				assertThat(fastDone.await(30, TimeUnit.SECONDS)).isTrue(); // <1>
			}
		}, false));
		IConnector connector = connect();
		TestProtocol first = new TestProtocol(null, false);
		TestProtocol second = new TestProtocol(null, false);
		first.open(connector); // <2>
		second.open(connector);
		assertThat(connector.getChannels()).hasSize(2);

		Future<Boolean> slow = call(first, 1, out -> {}).sendAsync();
		assertThat(call(first, 2, out -> {}).send()).isTrue(); // <3>
		assertThat(call(second, 2, out -> {}).send()).isTrue(); // <4>
		assertThat(slow.isDone()).isFalse();

		fastDone.countDown();
		assertThat(slow.get(30, TimeUnit.SECONDS)).isTrue();
	}
	// end::multiplexing[]

	// tag::order[]
	@Test
	void signalsOvertakeEachOther() throws Exception {
		List<Integer> handled = new CopyOnWriteArrayList<>();
		CountDownLatch second = new CountDownLatch(1);
		CountDownLatch both = new CountDownLatch(2);
		server.registerFactory(TestProtocol.factory((signalID, in) -> {
			if (signalID == 101) {
				second.await(30, TimeUnit.SECONDS); // <1>
			}
			handled.add((int) signalID);
			second.countDown();
			both.countDown();
		}, false));
		TestProtocol protocol = new TestProtocol(null, false);
		protocol.open(connect());
		tell(protocol, 101);
		tell(protocol, 102);
		assertThat(both.await(30, TimeUnit.SECONDS)).isTrue();
		assertThat(handled).containsExactly(102, 101); // <2>
	}

	@Test
	void signalsInOrder() throws Exception {
		List<Integer> handled = new CopyOnWriteArrayList<>();
		CountDownLatch all = new CountDownLatch(200);
		server.registerFactory(TestProtocol.factory((signalID, in) -> {
			if (signalID % 10 == 0) {
				Thread.sleep(1);
			}
			handled.add((int) signalID);
			all.countDown();
		}, true)); // <3>
		TestProtocol protocol = new TestProtocol(null, false);
		protocol.open(connect());
		for (int i = 100; i < 300; ++i) {
			tell(protocol, i);
		}
		assertThat(all.await(30, TimeUnit.SECONDS)).isTrue();
		assertThat(handled).isSorted();
	}
	// end::order[]

	// tag::streaming[]
	@Test
	void aBodyIsAStream() throws Exception {
		CountDownLatch received = new CountDownLatch(1);
		server.registerFactory(TestProtocol.factory((signalID, in) -> {
			assertThat(in.read()).isEqualTo(1);
			received.countDown(); // <1>
			assertThat(in.readAllBytes()).hasSize(1_000_000);
		}, false));
		TestProtocol protocol = new TestProtocol(null, false);
		protocol.open(connect());
		assertThat(call(protocol, 1, out -> {
			out.write(1);
			out.flush();
			assertThat(received.await(30, TimeUnit.SECONDS)).isTrue(); // <2>
			out.write(new byte[1_000_000]);
		}).send()).isTrue();
	}
	// end::streaming[]

	// tag::pressure[]
	@Test
	void aSenderDoesNotWaitForASlowReceiver() throws Exception {
		int megabytes = 64;
		CountDownLatch written = new CountDownLatch(1);
		AtomicLong read = new AtomicLong();
		server.registerFactory(TestProtocol.factory((signalID, in) -> {
			assertThat(written.await(30, TimeUnit.SECONDS)).isTrue(); // <1>
			byte[] buffer = new byte[1 << 16];
			for (int count = in.read(buffer); count >= 0; count = in.read(buffer)) {
				read.addAndGet(count);
			}
		}, false));
		TestProtocol protocol = new TestProtocol(null, false);
		protocol.open(connect());
		assertThat(call(protocol, 1, out -> {
			for (int i = 0; i < megabytes; ++i) {
				out.write(new byte[1 << 20]);
			}
			written.countDown(); // <2>
		}).send()).isTrue();
		assertThat(read.get()).isEqualTo((long) megabytes << 20);
	}
	// end::pressure[]

	@AfterAll
	static void testedWith() throws Exception {
		TestedWith.write(
				"The versions of the Net4j artifacts are those of the CDO BOM; the others are managed by the BOM of the Nasdanika SDK Runtime {runtime}.",
				SignalProtocol.class,
				IManagedContainer.class,
				org.eclipse.net4j.jvm.JVMUtil.class,
				TCPUtil.class,
				OpenTelemetry.class,
				io.opentelemetry.sdk.OpenTelemetrySdk.class);
	}

}
