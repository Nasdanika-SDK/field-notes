package org.nasdanika.sdk.fieldnotes.net4j.signals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.eclipse.net4j.signal.RemoteException;
import org.eclipse.net4j.tcp.ITCPAcceptor;
import org.eclipse.net4j.tcp.TCPUtil;
import org.eclipse.net4j.util.container.ContainerUtil;
import org.eclipse.net4j.util.container.IManagedContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.nasdanika.sdk.fieldnotes.net4j.signals.Counting.ClientProtocol;
import org.nasdanika.sdk.fieldnotes.net4j.signals.Counting.ServerProtocol;
import org.nasdanika.sdk.fieldnotes.net4j.signals.Counting.SquareRequest;
import org.nasdanika.sdk.fieldnotes.net4j.telemetry.Net4jTelemetry;
import org.nasdanika.sdk.fieldnotes.support.RecordedTelemetry;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Scope;
import io.opentelemetry.sdk.trace.data.SpanData;

/**
 * The evidence for the section about telemetry: spans on both sides of a connection in one trace.
 */
@Timeout(60)
class TelemetryTests {

	private final RecordedTelemetry telemetry = new RecordedTelemetry();
	private IManagedContainer server;
	private IManagedContainer client;

	@BeforeEach
	void start() {
		server = ContainerUtil.createInitializedContainer();
		client = ContainerUtil.createInitializedContainer();
		server.registerFactory(new ServerProtocol.Factory());
	}

	@AfterEach
	void stop() {
		client.deactivate();
		server.deactivate();
		telemetry.close();
	}

	private ClientProtocol open() {
		ITCPAcceptor acceptor = TCPUtil.getAcceptor(server, "localhost:0");
		ClientProtocol protocol = new ClientProtocol();
		protocol.open(TCPUtil.getConnector(client, "localhost:" + acceptor.getBoundPort()));
		return protocol;
	}

	private Span span(String name) {
		return telemetry.service("client").getTracer("note").spanBuilder(name).startSpan();
	}

	// tag::trace[]
	@Test
	void aTraceAcrossTheConnection() throws Exception {
		Net4jTelemetry.install(server, telemetry.service("server")); // <1>
		Net4jTelemetry.install(client, telemetry.service("client"));
		ClientProtocol protocol = open();

		Span span = span("compute");
		try (Scope scope = span.makeCurrent()) {
			protocol.square(12);
		} finally {
			span.end();
		}

		List<SpanData> spans = telemetry.await(finished -> finished.size() == 5);
		assertThat(RecordedTelemetry.write("trace", spans)).isEqualTo("""
				compute                   INTERNAL  client
				  counting/Square         CLIENT    client
				    counting/Square       SERVER    server
				      counting/Squared    PRODUCER  server
				        counting/Squared  CONSUMER  client
				"""); // <2>
	}
	// end::trace[]

	@Test
	void anAsynchronousCall() throws Exception {
		Net4jTelemetry.install(server, telemetry.service("server"));
		Net4jTelemetry.install(client, telemetry.service("client"));
		ClientProtocol protocol = open();
		Span span = span("compute");
		try (Scope scope = span.makeCurrent()) {
			assertThat(new SquareRequest(protocol, 12).sendAsync().get(30, TimeUnit.SECONDS)).isEqualTo(144);
		} finally {
			span.end();
		}
		List<SpanData> spans = telemetry.await(finished -> finished.size() == 5);
		assertThat(spans).hasSize(5).extracting(SpanData::getTraceId).containsOnly(span.getSpanContext().getTraceId());
	}

	@Test
	void aFailure() throws Exception {
		Net4jTelemetry.install(server, telemetry.service("server"));
		Net4jTelemetry.install(client, telemetry.service("client"));
		ClientProtocol protocol = open();
		assertThatThrownBy(() -> protocol.square(1_000_000)).isInstanceOf(RemoteException.class);
		List<SpanData> spans = telemetry.await(finished -> finished.size() == 4);
		RecordedTelemetry.write("failure", spans);
		assertThat(spans)
			.filteredOn(span -> span.getStatus().getStatusCode() == StatusCode.ERROR)
			.extracting(span -> span.getKind() + " " + span.getAttributes().get(AttributeKey.stringKey("error.type")))
			.containsExactlyInAnyOrder(
					"CLIENT org.eclipse.net4j.signal.RemoteException",
					"SERVER java.lang.ArithmeticException");
	}

	@Test
	void durations() throws Exception {
		Net4jTelemetry.install(server, telemetry.service("server"));
		Net4jTelemetry.install(client, telemetry.service("client"));
		ClientProtocol protocol = open();
		for (int i = 0; i < 10; ++i) {
			protocol.square(i);
		}
		telemetry.await(finished -> finished.size() == 40);
		assertThat(telemetry.metrics("client")).singleElement().satisfies(metric -> {
			assertThat(metric.getName()).isEqualTo("rpc.client.call.duration");
			assertThat(metric.getHistogramData().getPoints()).singleElement().satisfies(point -> assertThat(point.getCount()).isEqualTo(10));
		});
		assertThat(telemetry.metrics("server")).singleElement().satisfies(metric -> {
			assertThat(metric.getName()).isEqualTo("rpc.server.call.duration");
			assertThat(metric.getHistogramData().getPoints()).singleElement().satisfies(point -> assertThat(point.getCount()).isEqualTo(10));
		});
	}

	// tag::compatibility[]
	@Test
	void aClientWithoutTelemetry() throws Exception {
		Net4jTelemetry.install(server, telemetry.service("server"));
		ClientProtocol protocol = open();
		assertThat(protocol.square(12)).isEqualTo(144); // <1>
		assertThat(protocol.squared.poll(10, TimeUnit.SECONDS)).isEqualTo(12); // <2>
		assertThat(telemetry.await(finished -> finished.size() == 2)).hasSize(2);
	}

	@Test
	void aServerWithoutTelemetry() {
		Net4jTelemetry.install(client, telemetry.service("client"));
		assertThatThrownBy(() -> open().square(12)).isInstanceOf(RemoteException.class); // <3>
	}

	@Test
	void aServerWithoutTelemetryAndAClientThatKnows() throws Exception {
		Net4jTelemetry.install(client, telemetry.service("client"), false); // <4>
		assertThat(open().square(12)).isEqualTo(144);
	}
	// end::compatibility[]

}
