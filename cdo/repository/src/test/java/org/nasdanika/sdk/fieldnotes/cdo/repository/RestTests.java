package org.nasdanika.sdk.fieldnotes.cdo.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nasdanika.sdk.fieldnotes.cdo.repository.RepositoryTests.addLibrary;
import static org.nasdanika.sdk.fieldnotes.cdo.repository.RepositoryTests.library;
import static org.nasdanika.sdk.fieldnotes.cdo.repository.RepositoryTests.memory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.emf.cdo.common.commit.CDOCommitInfo;
import org.eclipse.emf.cdo.common.id.CDOIDUtil;
import org.eclipse.emf.cdo.util.CDOUtil;
import org.eclipse.emf.cdo.view.CDOView;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;

import io.opentelemetry.api.OpenTelemetry;

/**
 * The evidence for the note's part about REST: the same repository over HTTP.
 */
@Timeout(60)
class RestTests {

	private static final OpenTelemetry NOOP = OpenTelemetry.noop();

	private final HttpClient http = HttpClient.newHttpClient();

	// tag::rest[]
	@Test
	void theSameRepositoryOverHttp() throws Exception {
		EPackage model = Library.createPackage();
		try (Server server = new Server(memory(), NOOP);
				RestServer rest = new RestServer(server.repository, NOOP);
				Client client = new Client(server.port, model, NOOP)) {
			CDOCommitInfo created = addLibrary(client, model);
			CDOView view = client.session.openView();
			EObject library = library(view);
			StringBuilder id = new StringBuilder();
			CDOIDUtil.write(id, CDOUtil.getCDOObject(library).cdoID()); // <1>
			String repository = "http://127.0.0.1:" + rest.port + "/cdo/api/cdo/v1/repositories/library";

			String rename = """
				{
				  "expectedVersions": { "%s": 1 },
				  "operations": [
				    { "op": "set", "object": "%s", "feature": "name", "value": "Central Library" }
				  ]
				}
				""".formatted(id, id);
			HttpResponse<String> renamed = post(repository + "/commits", rename); // <2>
			assertThat(renamed.statusCode()).isEqualTo(200);
			assertThat(view.waitForUpdate(timestamp(renamed.body()), 10_000)).isTrue(); // <3>
			assertThat(Library.<String>get(library, "name")).isEqualTo("Central Library");

			assertThat(post(repository + "/commits", rename).statusCode()).isEqualTo(409); // <4>

			String now = get(repository + "/objects/" + id);
			assertThat(now).contains("Central Library");
			String timestamp = "?timestamp=" + created.getTimeStamp();
			String then = get(repository + "/objects/" + id + timestamp); // <5>
			assertThat(then).contains("City Library");
			write("object.json", then);
		}
	}
	// end::rest[]

	private HttpResponse<String> post(String uri, String json) throws Exception {
		return http.send(HttpRequest.newBuilder(URI.create(uri)).header("Content-Type", "application/json").POST(BodyPublishers.ofString(json)).build(), BodyHandlers.ofString());
	}

	private String get(String uri) throws Exception {
		return http.send(HttpRequest.newBuilder(URI.create(uri)).build(), BodyHandlers.ofString()).body();
	}

	/** The time of a commit, from the answer to the request that made it. */
	private static long timestamp(String json) throws Exception {
		try (JsonParser parser = new JsonFactory().createParser(json)) {
			while (parser.nextToken() != null) {
				if (parser.currentToken() == JsonToken.VALUE_NUMBER_INT && "timestamp".equals(parser.currentName())) {
					return parser.getLongValue();
				}
			}
		}
		throw new IllegalArgumentException("No timestamp in " + json);
	}

	private static void write(String name, String json) throws Exception {
		Path evidence = Files.createDirectories(Path.of(System.getProperty("fieldnotes.target", "target"), "evidence"));
		JsonFactory factory = new JsonFactory();
		try (JsonParser parser = factory.createParser(json);
				JsonGenerator generator = factory.createGenerator(Files.newBufferedWriter(evidence.resolve(name))).useDefaultPrettyPrinter()) {
			while (parser.nextToken() != null) {
				generator.copyCurrentEvent(parser);
			}
		}
	}

}
