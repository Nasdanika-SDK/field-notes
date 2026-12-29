package org.nasdanika.sdk.fieldnotes.cdo.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nasdanika.sdk.fieldnotes.cdo.repository.RepositoryTests.addLibrary;
import static org.nasdanika.sdk.fieldnotes.cdo.repository.RepositoryTests.library;
import static org.nasdanika.sdk.fieldnotes.cdo.repository.RepositoryTests.memory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.List;

import org.eclipse.emf.cdo.common.commit.CDOCommitInfo;
import org.eclipse.emf.cdo.common.id.CDOIDUtil;
import org.eclipse.emf.cdo.transaction.CDOTransaction;
import org.eclipse.emf.cdo.util.CDOUtil;
import org.eclipse.emf.cdo.view.CDOView;
import org.eclipse.emf.cdo.view.CDOViewInvalidationEvent;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.net4j.util.event.IListener;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.nasdanika.sdk.fieldnotes.support.RecordedTelemetry;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.sdk.metrics.data.HistogramPointData;
import io.opentelemetry.sdk.trace.data.SpanData;

/**
 * The evidence for the note's part about telemetry: one trace from a client through the server to
 * the other clients, over Net4j and over HTTP.
 */
@Timeout(60)
class TelemetryTests {

	private static SpanData span(List<SpanData> spans, String service, String name) {
		return spans.stream()
			.filter(span -> name.equals(span.getName()) && service.equals(span.getResource().getAttribute(AttributeKey.stringKey("service.name"))))
			.findFirst()
			.orElseThrow(() -> new AssertionError(name + " of " + service + " is not in\n" + RecordedTelemetry.tree(spans)));
	}

	/** A listener which does something when the view changes, in a span of its own. */
	// tag::reaction[]
	private static IListener reaction(OpenTelemetry openTelemetry) {
		return event -> {
			if (event instanceof CDOViewInvalidationEvent) {
				Tracer tracer = openTelemetry.getTracer("application");
				tracer.spanBuilder("refresh the screen").startSpan().end(); // <1>
			}
		};
	}
	// end::reaction[]

	private static boolean reacted(List<SpanData> spans) {
		return spans.stream().anyMatch(span -> span.getName().equals("refresh the screen"));
	}

	// tag::commit[]
	@Test
	void aCommitIsOneTraceUpToTheOtherClients() throws Exception {
		EPackage model = Library.createPackage();
		try (RecordedTelemetry telemetry = new RecordedTelemetry()) {
			OpenTelemetry editor = telemetry.service("editor");
			OpenTelemetry viewer = telemetry.service("viewer");
			try (Server server = new Server(memory(), telemetry.service("server"));
					Client editing = new Client(server.port, model, editor);
					Client viewing = new Client(server.port, Library.createPackage(), viewer)) {
				addLibrary(editing, model);
				CDOView view = viewing.session.openView();
				library(view);
				view.addListener(reaction(viewer));
				CDOTransaction transaction = editing.session.openTransaction();
				EObject library = library(transaction);
				telemetry.reset();

				Span rename = editor.getTracer("application").spanBuilder("rename the library").startSpan();
				CDOCommitInfo commit;
				try (Scope scope = rename.makeCurrent()) { // <1>
					Library.set(library, "name", "Central Library");
					commit = transaction.commit();
				} finally {
					rename.end();
				}

				List<SpanData> spans = telemetry.await(TelemetryTests::reacted);
				RecordedTelemetry.write("commit", spans);
				assertThat(span(spans, "viewer", "refresh the screen").getTraceId()) // <2>
					.isEqualTo(rename.getSpanContext().getTraceId());
				SpanData committed = span(spans, "server", "cdo/CommitTransaction");
				assertThat(committed.getAttributes().get(AttributeKey.longKey("cdo.commit.timestamp")))
					.isEqualTo(commit.getTimeStamp()); // <3>
			}
		}
	}
	// end::commit[]

	// tag::http[]
	@Test
	void aRequestOverHttpIsOneTraceUpToTheNativeClients() throws Exception {
		EPackage model = Library.createPackage();
		try (RecordedTelemetry telemetry = new RecordedTelemetry()) {
			OpenTelemetry script = telemetry.service("script");
			OpenTelemetry serverTelemetry = telemetry.service("server");
			OpenTelemetry viewer = telemetry.service("viewer");
			try (Server server = new Server(memory(), serverTelemetry);
					RestServer rest = new RestServer(server.repository, serverTelemetry);
					Client viewing = new Client(server.port, model, viewer)) {
				addLibrary(viewing, model);
				CDOView view = viewing.session.openView();
				StringBuilder id = new StringBuilder();
				CDOIDUtil.write(id, CDOUtil.getCDOObject(library(view)).cdoID());
				view.addListener(reaction(viewer));
				telemetry.reset();

				URI commits = URI.create(
						"http://127.0.0.1:" + rest.port + "/cdo/api/cdo/v1/repositories/library/commits");
				Span rename = script.getTracer("application").spanBuilder("rename the library").startSpan();
				try (Scope scope = rename.makeCurrent()) {
					HttpRequest.Builder request = HttpRequest
						.newBuilder(commits)
						.header("Content-Type", "application/json")
						.POST(BodyPublishers.ofString("""
							{ "operations": [
							  { "op": "set", "object": "%s", "feature": "name", "value": "Central Library" }
							] }
							""".formatted(id)));
					script.getPropagators().getTextMapPropagator()
						.inject(Context.current(), request, HttpRequest.Builder::header); // <1>
					HttpClient http = HttpClient.newHttpClient();
					assertThat(http.send(request.build(), BodyHandlers.ofString()).statusCode()).isEqualTo(200);
				} finally {
					rename.end();
				}

				List<SpanData> spans = telemetry.await(TelemetryTests::reacted);
				RecordedTelemetry.write("http", spans);
				assertThat(span(spans, "viewer", "refresh the screen").getTraceId()) // <2>
					.isEqualTo(rename.getSpanContext().getTraceId());
			}
		}
	}
	// end::http[]

	// tag::metrics[]
	@Test
	void theServerMeasuresItsCalls() throws Exception {
		EPackage model = Library.createPackage();
		try (RecordedTelemetry telemetry = new RecordedTelemetry()) {
			try (Server server = new Server(memory(), telemetry.service("server"));
					Client client = new Client(server.port, model, OpenTelemetry.noop())) { // <1>
				addLibrary(client, model);
				AttributeKey<String> method = AttributeKey.stringKey("rpc.method");
				List<HistogramPointData> points = telemetry.metrics("server").stream()
					.filter(metric -> metric.getName().equals("rpc.server.call.duration"))
					.flatMap(metric -> metric.getHistogramData().getPoints().stream())
					.toList();
				assertThat(points)
					.filteredOn(point -> "cdo/CommitTransaction".equals(point.getAttributes().get(method)))
					.singleElement()
					.satisfies(point -> assertThat(point.getCount()).isEqualTo(1));
			}
		}
	}
	// end::metrics[]

}
