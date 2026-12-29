package org.nasdanika.sdk.fieldnotes.cdo.repository;

import java.util.Map;

import org.eclipse.emf.cdo.server.IRepository;
import org.eclipse.emf.cdo.server.rest.CDORestService;
import org.eclipse.emf.cdo.server.rest.jetty.CDORestJettyHandler;
import org.eclipse.jetty.http.HttpField;
import org.eclipse.jetty.server.Handler;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.server.handler.ContextHandler;
import org.eclipse.jetty.util.Callback;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.TextMapGetter;

/**
 * CDO's REST API for a repository, on Jetty, with a span for each request.
 */
// tag::rest[]
final class RestServer implements AutoCloseable {

	private final CDORestService service;
	private final Server jetty = new Server();
	final int port;

	RestServer(IRepository repository, OpenTelemetry openTelemetry) throws Exception {
		service = new CDORestService(Map.of(repository.getName(), repository)); // <1>
		service.activate();

		ContextHandler context = new ContextHandler("/cdo");
		Handler handler = new CDORestJettyHandler(service);
		context.setHandler(new TracingHandler(openTelemetry, handler)); // <2>
		jetty.setHandler(context);
		ServerConnector connector = new ServerConnector(jetty);
		connector.setHost("127.0.0.1"); // <3>
		jetty.addConnector(connector);
		jetty.start();
		port = connector.getLocalPort();
	}

	@Override
	public void close() throws Exception {
		jetty.stop();
		service.deactivate();
	}

}
// end::rest[]

// tag::tracing[]
final class TracingHandler extends Handler.Wrapper {

	private static final TextMapGetter<Request> HEADERS = new TextMapGetter<>() {

		@Override
		public Iterable<String> keys(Request request) {
			return request.getHeaders().stream().map(HttpField::getName).toList();
		}

		@Override
		public String get(Request request, String name) {
			return request.getHeaders().get(name);
		}

	};

	private final OpenTelemetry openTelemetry;

	TracingHandler(OpenTelemetry openTelemetry, Handler handler) {
		super(handler);
		this.openTelemetry = openTelemetry;
	}

	@Override
	public boolean handle(Request request, Response response, Callback callback) throws Exception {
		Context parent = openTelemetry.getPropagators().getTextMapPropagator()
			.extract(Context.root(), request, HEADERS); // <1>
		String route = route(request.getHttpURI().getPath());
		Span span = openTelemetry.getTracer("org.nasdanika.sdk.fieldnotes.cdo.rest")
			.spanBuilder(request.getMethod() + " " + route)
			.setParent(parent)
			.setSpanKind(SpanKind.SERVER)
			.setAttribute("http.request.method", request.getMethod())
			.setAttribute("http.route", route)
			.setAttribute("url.path", request.getHttpURI().getPath())
			.setAttribute("url.scheme", request.getHttpURI().getScheme())
			.startSpan();
		try (Scope scope = span.makeCurrent()) { // <2>
			return super.handle(request, response, callback);
		} finally {
			span.setAttribute("http.response.status_code", response.getStatus());
			if (response.getStatus() >= 500) {
				span.setStatus(StatusCode.ERROR);
				span.setAttribute("error.type", Integer.toString(response.getStatus()));
			}
			span.end();
		}
	}

	/** The path with names and identifiers replaced, as in the API's OpenAPI document. */
	private static String route(String path) {
		return path
			.replaceFirst("(/repositories/)[^/]+", "$1{repository}")
			.replaceFirst("(/objects/).+", "$1{objectId}")
			.replaceFirst("(/resources/).+", "$1{resourcePath}");
	}

}
// end::tracing[]
