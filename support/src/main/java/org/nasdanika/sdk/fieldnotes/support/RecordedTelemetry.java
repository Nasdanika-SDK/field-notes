package org.nasdanika.sdk.fieldnotes.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.propagation.ContextPropagators;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.common.Clock;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.metrics.data.MetricData;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.testing.exporter.InMemoryMetricReader;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;

/**
 * OpenTelemetry for the tests of a note, recorded in memory. Each service has an SDK of its own, as
 * it would in a process of its own, so a span of one service can have a parent in another only if
 * the trace context went over the wire.
 */
public final class RecordedTelemetry implements AutoCloseable {

	private static final AttributeKey<String> SERVICE_NAME = AttributeKey.stringKey("service.name");

	private record Service(OpenTelemetrySdk sdk, InMemorySpanExporter spans, InMemoryMetricReader metrics) {}

	/** One clock for all services, so that the order of their spans can be told. */
	private static final Clock CLOCK = new Clock() {

		private final long offset = System.currentTimeMillis() * 1_000_000 - System.nanoTime();

		@Override
		public long now() {
			return offset + System.nanoTime();
		}

		@Override
		public long nanoTime() {
			return System.nanoTime();
		}

	};

	private final Map<String, Service> services = new LinkedHashMap<>();

	/**
	 * @param service The service's name
	 * @return Its OpenTelemetry, with W3C trace context propagation
	 */
	public synchronized OpenTelemetry service(String service) {
		return services.computeIfAbsent(service, name -> {
			InMemorySpanExporter spans = InMemorySpanExporter.create();
			InMemoryMetricReader metrics = InMemoryMetricReader.create();
			Resource resource = Resource.create(Attributes.of(SERVICE_NAME, name));
			OpenTelemetrySdk sdk = OpenTelemetrySdk.builder()
				.setTracerProvider(SdkTracerProvider.builder().setClock(CLOCK).setResource(resource).addSpanProcessor(SimpleSpanProcessor.create(spans)).build())
				.setMeterProvider(SdkMeterProvider.builder().setResource(resource).registerMetricReader(metrics).build())
				.setPropagators(ContextPropagators.create(W3CTraceContextPropagator.getInstance()))
				.build();
			return new Service(sdk, spans, metrics);
		}).sdk();
	}

	/**
	 * @return The finished spans of all services, in the order they started
	 */
	public synchronized List<SpanData> spans() {
		return services.values().stream()
			.flatMap(service -> service.spans().getFinishedSpanItems().stream())
			.sorted(Comparator.comparingLong(SpanData::getStartEpochNanos))
			.toList();
	}

	/**
	 * Waits until the finished spans are what is expected: the other side of a connection may finish
	 * its span after this side has its answer.
	 * @return The finished spans, expected or not, ten seconds later at the latest
	 */
	public List<SpanData> await(Predicate<List<SpanData>> expected) throws InterruptedException {
		long deadline = System.nanoTime() + 10_000_000_000L;
		List<SpanData> spans = spans();
		while (!expected.test(spans) && System.nanoTime() < deadline) {
			Thread.sleep(10);
			spans = spans();
		}
		return spans;
	}

	/** @return The metrics of a service */
	public synchronized Collection<MetricData> metrics(String service) {
		return services.get(service).metrics().collectAllMetrics();
	}

	/** Forgets the spans recorded so far. */
	public synchronized void reset() {
		services.values().forEach(service -> service.spans().reset());
	}

	/**
	 * Writes the traces to <code>evidence/&lt;name&gt;.txt</code> in the module's target directory.
	 * @see #tree(Collection)
	 */
	public static String write(String name, Collection<SpanData> spans) throws IOException {
		String tree = tree(spans);
		Path evidence = Path.of(System.getProperty("fieldnotes.target", "target"), "evidence");
		Files.createDirectories(evidence);
		Files.writeString(evidence.resolve(name + ".txt"), tree);
		return tree;
	}

	/**
	 * Prints spans as trees, a tree per trace: the span's name, its kind and the service that recorded
	 * it, a line per span, siblings in the order they started. Durations and identifiers are left out,
	 * because they differ from run to run.
	 */
	public static String tree(Collection<SpanData> spans) {
		List<SpanData> sorted = new ArrayList<>(spans);
		sorted.sort(Comparator.comparingLong(SpanData::getStartEpochNanos));
		int width = 0;
		for (SpanData span : sorted) {
			width = Math.max(width, 2 * depth(span, sorted) + span.getName().length());
		}
		StringBuilder out = new StringBuilder();
		for (SpanData span : sorted) {
			if (parent(span, sorted) == null) {
				append(span, 0, width, sorted, out);
			}
		}
		return out.toString();
	}

	private static SpanData parent(SpanData span, List<SpanData> spans) {
		return spans.stream()
			.filter(other -> other.getTraceId().equals(span.getTraceId()) && other.getSpanId().equals(span.getParentSpanId()))
			.findFirst()
			.orElse(null);
	}

	private static int depth(SpanData span, List<SpanData> spans) {
		SpanData parent = parent(span, spans);
		return parent == null ? 0 : 1 + depth(parent, spans);
	}

	private static void append(SpanData span, int depth, int width, List<SpanData> spans, StringBuilder out) {
		String name = "  ".repeat(depth) + span.getName();
		out.append(name)
			.append(" ".repeat(width - name.length()))
			.append(String.format("  %-8s  %s", span.getKind(), span.getResource().getAttribute(SERVICE_NAME)))
			.append(span.getStatus().getStatusCode() == StatusCode.ERROR ? "  ERROR" : "")
			.append('\n');
		for (SpanData other : spans) {
			if (other.getTraceId().equals(span.getTraceId()) && other.getParentSpanId().equals(span.getSpanId())) {
				append(other, depth + 1, width, spans, out);
			}
		}
	}

	@Override
	public synchronized void close() {
		services.values().forEach(service -> service.sdk().close());
	}

}
