package org.nasdanika.sdk.fieldnotes.cdo.authentication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Path;
import java.util.Map;

import org.eclipse.emf.cdo.net4j.CDONet4jSession;
import org.eclipse.emf.cdo.net4j.CDONet4jSessionConfiguration;
import org.eclipse.emf.cdo.net4j.CDONet4jUtil;
import org.eclipse.emf.cdo.server.rest.CDORestService;
import org.eclipse.emf.cdo.server.rest.jetty.CDORestJettyHandler;
import org.eclipse.emf.cdo.transaction.CDOTransaction;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.server.handler.ContextHandler;
import org.eclipse.net4j.acceptor.IAcceptor;
import org.eclipse.net4j.connector.ConnectorCredentialsInjector;
import org.eclipse.net4j.connector.IConnector;
import org.eclipse.net4j.tcp.TCPUtil;
import org.eclipse.net4j.tcp.ssl.SSLUtil;
import org.eclipse.net4j.util.container.ContainerUtil;
import org.eclipse.net4j.util.container.IManagedContainer;
import org.eclipse.net4j.util.lifecycle.LifecycleException;
import org.eclipse.net4j.util.security.ChallengeNegotiator;
import org.eclipse.net4j.util.security.INegotiatorAware;
import org.eclipse.net4j.util.security.PasswordCredentialsProvider;
import org.eclipse.net4j.util.security.Randomizer;
import org.eclipse.net4j.util.security.UserManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * The evidence for the note's second part: what can be read on the way, users of a connection, and
 * the door that a user manager does not watch.
 */
@Timeout(60)
class TransportTests {

	private static UserManager alice() {
		UserManager users = new UserManager();
		users.addUser("alice", "open-sesame".toCharArray());
		return users;
	}

	/** Commits a resource with a name that is easy to find. */
	private static void commitPlans(Client client) throws Exception {
		CDOTransaction transaction = client.session.openTransaction();
		transaction.createResource("/secret-plans");
		transaction.commit();
	}

	// tag::wire[]
	@Test
	void thePasswordIsHiddenAndTheModelIsNot() throws Exception {
		try (Server server = new Server(alice()); Wire wire = new Wire(server.port)) {
			try (Client client = new Client(wire.port, "alice", "open-sesame")) { // <1>
				commitPlans(client);
			}
			assertThat(wire.carried("open-sesame")).isFalse(); // <2>
			assertThat(wire.carried("alice")).isTrue();
			assertThat(wire.carried("secret-plans")).isTrue(); // <3>
		}
	}
	// end::wire[]

	// tag::keytool[]
	/** Makes a key and a certificate for the name, as a file for the server and for the client. */
	private static void createKey(Path file, String host) throws IOException, InterruptedException {
		Path keytool = Path.of(System.getProperty("java.home"), "bin", "keytool");
		Process process = new ProcessBuilder(keytool.toString(), "-genkeypair", "-alias", "library",
				"-keyalg", "EC", "-dname", "CN=" + host, "-validity", "2",
				"-storetype", "PKCS12", "-keystore", file.toString(), "-storepass", "changeit")
			.redirectErrorStream(true)
			.start();
		String output = new String(process.getInputStream().readAllBytes());
		assertThat(process.waitFor()).as(output).isZero();
	}
	// end::keytool[]

	// tag::tls[]
	@Test
	void tlsHidesTheModelToo(@TempDir Path directory) throws Exception {
		Path key = directory.resolve("key.p12");
		createKey(key, "library.example");
		SSLUtil.setDefaultKeyPath(key.toUri().toString()); // <1>
		SSLUtil.setDefaultTrustPath(key.toUri().toString()); // <2>
		SSLUtil.setDefaultPassPhrase("changeit");
		try (Server server = new Server(alice(), true); Wire wire = new Wire(server.port)) {
			var credentials = new PasswordCredentialsProvider("alice", "open-sesame");
			try (Client client = new Client(wire.port, credentials, null, true)) { // <3>
				commitPlans(client);
			}
			assertThat(wire.carried("alice")).isFalse();
			assertThat(wire.carried("secret-plans")).isFalse();
		}
	}
	// end::tls[]

	// tag::connection[]
	@Test
	void theUserOfAConnectionIsNotTheUserOfASession() throws Exception {
		UserManager users = alice();
		users.activate();
		Randomizer randomizer = new Randomizer();
		randomizer.activate();
		ChallengeNegotiator negotiator = new ChallengeNegotiator();
		negotiator.setUserManager(users); // <1>
		negotiator.setRandomizer(randomizer);
		negotiator.activate();
		try (Server server = new Server(null)) {
			server.container.addPostProcessor((container, group, type, name, element) -> { // <2>
				if (element instanceof IAcceptor && element instanceof INegotiatorAware acceptor) {
					acceptor.setNegotiator(negotiator);
				}
				return element;
			});
			int port = TCPUtil.getAcceptor(server.container, "127.0.0.1:0").getBoundPort();

			IConnector alice = connect(port, "open-sesame");
			assertThat(alice.getUserID()).isEqualTo("alice");
			assertThat(openSession(alice).getUserID()).isNull(); // <3>

			assertThatThrownBy(() -> connect(port, "guess")) // <4>
				.isInstanceOf(LifecycleException.class);
			assertThatThrownBy(() -> openSession(connect(port, null)))
				.isInstanceOf(RuntimeException.class);
		}
	}

	private static IConnector connect(int port, String password) {
		String address = "127.0.0.1:" + port;
		IManagedContainer container = ContainerUtil.createInitializedContainer();
		if (password != null) {
			container.addPostProcessor(new ConnectorCredentialsInjector( // <5>
					address, new PasswordCredentialsProvider("alice", password)));
		}
		return TCPUtil.getConnector(container, address);
	}

	private static CDONet4jSession openSession(IConnector connector) {
		CDONet4jSessionConfiguration configuration = CDONet4jUtil.createNet4jSessionConfiguration();
		configuration.setConnector(connector);
		configuration.setRepositoryName(Server.REPOSITORY);
		return configuration.openNet4jSession();
	}
	// end::connection[]

	// tag::rest[]
	@Test
	void restDoesNotAskTheUserManager() throws Exception {
		try (Server server = new Server(alice())) {
			try (Client client = new Client(server.port, "alice", "open-sesame")) {
				commitPlans(client);
			}
			var service = new CDORestService(Map.of(Server.REPOSITORY, server.repository));
			service.activate();
			var jetty = new org.eclipse.jetty.server.Server(new InetSocketAddress("127.0.0.1", 0));
			jetty.setHandler(new ContextHandler(new CDORestJettyHandler(service), "/cdo"));
			jetty.start();
			try {
				int port = ((ServerConnector) jetty.getConnectors()[0]).getLocalPort();
				HttpResponse<String> response = HttpClient.newHttpClient().send(
						HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port
								+ "/cdo/api/cdo/v1/repositories/library/resources/")).build(), // <1>
						BodyHandlers.ofString());
				assertThat(response.statusCode()).isEqualTo(200);
				assertThat(response.body()).contains("secret-plans"); // <2>
			} finally {
				jetty.stop();
				service.deactivate();
			}
		}
	}
	// end::rest[]

}
