package org.nasdanika.sdk.fieldnotes.cdo.security;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Set;

import org.eclipse.emf.cdo.server.IRepository;
import org.eclipse.emf.cdo.server.rest.CDORestAuthenticationException;
import org.eclipse.emf.cdo.server.rest.CDORestAuthenticator;
import org.eclipse.emf.cdo.server.rest.CDORestRepositoryProvider;
import org.eclipse.emf.cdo.server.rest.CDORestRequest;
import org.eclipse.emf.cdo.server.rest.CDORestService;
import org.eclipse.emf.cdo.server.rest.jetty.CDORestJettyHandler;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.server.handler.ContextHandler;
import org.eclipse.net4j.util.security.IAuthenticator;

/**
 * CDO's REST API for a repository, on Jetty, with or without a question about who is asking.
 */
final class RestServer implements AutoCloseable {

	// tag::basic[]
	/** Asks for a name and a password as HTTP does, and has them checked as for CDO. */
	record BasicAuthentication(IAuthenticator users) implements CDORestAuthenticator {

		@Override
		public String authenticate(CDORestRequest request, IRepository repository) {
			for (String header : request.getHeaderValues("Authorization")) {
				if (header.startsWith("Basic ")) {
					String[] credentials = new String(Base64.getDecoder().decode(header.substring(6)),
							StandardCharsets.UTF_8).split(":", 2);
					try {
						users.authenticate(credentials[0], credentials[1].toCharArray()); // <1>
						return credentials[0];
					} catch (SecurityException e) {
						break;
					}
				}
			}
			throw new CDORestAuthenticationException("Access denied", getChallenge());
		}

		@Override
		public String getChallenge() {
			return "Basic realm=\"library\"";
		}

	}
	// end::basic[]

	// tag::provider[]
	record Provider(IRepository repository, CDORestAuthenticator authenticator)
			implements CDORestRepositoryProvider {

		@Override
		public IRepository getRepository(String name) {
			return repository.getName().equals(name) ? repository : null;
		}

		@Override
		public Set<String> getRepositoryNames() {
			return Set.of(repository.getName());
		}

		@Override
		public CDORestAuthenticator getAuthenticator(String name) {
			return authenticator; // <1>
		}

		@Override
		public long getUserIDRetentionTimeout(String name) {
			return 0; // <2>
		}

	}
	// end::provider[]

	private final CDORestService service;
	private final org.eclipse.jetty.server.Server jetty;
	private final int port;

	RestServer(IRepository repository, CDORestAuthenticator authenticator) throws Exception {
		service = new CDORestService(new Provider(repository, authenticator));
		service.activate();
		jetty = new org.eclipse.jetty.server.Server(new InetSocketAddress("127.0.0.1", 0));
		jetty.setHandler(new ContextHandler(new CDORestJettyHandler(service), "/cdo"));
		jetty.start();
		port = ((ServerConnector) jetty.getConnectors()[0]).getLocalPort();
	}

	/** Gets the library, with a name and a password if there is one. */
	HttpResponse<String> getLibrary(String user, String password) throws Exception {
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(
				"http://127.0.0.1:" + port + "/cdo/api/cdo/v1/repositories/library/resources/library"));
		if (user != null) {
			String credentials = user + ":" + password;
			request.header("Authorization", "Basic "
					+ Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8)));
		}
		return HttpClient.newHttpClient().send(request.build(), BodyHandlers.ofString());
	}

	@Override
	public void close() throws Exception {
		jetty.stop();
		service.deactivate();
	}

}
