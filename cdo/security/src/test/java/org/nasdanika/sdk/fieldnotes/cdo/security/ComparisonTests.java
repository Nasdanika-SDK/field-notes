package org.nasdanika.sdk.fieldnotes.cdo.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Client.library;
import static org.nasdanika.sdk.fieldnotes.cdo.security.RealmTests.addLibrary;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Server.memory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.cdo.common.security.NoPermissionException;
import org.eclipse.emf.cdo.server.IRepository;
import org.eclipse.emf.cdo.server.IStore;
import org.eclipse.emf.cdo.server.embedded.CDOEmbeddedRepositoryConfig;
import org.eclipse.emf.cdo.server.security.SecurityManagerUtil;
import org.eclipse.emf.cdo.transaction.CDOTransaction;
import org.eclipse.emf.cdo.util.CommitException;
import org.eclipse.emf.cdo.view.CDOQuery;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.net4j.signal.RemoteException;
import org.eclipse.net4j.signal.SignalProtocolDeactivatedException;
import org.eclipse.net4j.util.container.ContainerUtil;
import org.eclipse.net4j.util.container.IManagedContainer;
import org.eclipse.net4j.util.security.NotAuthenticatedException;
import org.eclipse.net4j.util.security.UserManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.nasdanika.sdk.fieldnotes.cdo.security.Server.Guard;

/**
 * The comparison of the note: the same attempts at the doors of four servers. The answers are written
 * as a table, which the note includes.
 */
@Timeout(120)
class ComparisonTests {

	/** Something that somebody tries. It returns whether it worked. */
	private interface Attempt {
		boolean at(Server server) throws Exception;
	}

	/** An attempt and its results, in the order of the guards. */
	private record Question(String text, List<String> answers, Attempt attempt) {}

	private static final List<Question> QUESTIONS = List.of(
			new Question("Somebody without a password opens a session", List.of("yes", "no", "no", "no"), server -> {
				new Client(server.port, null).close();
				return true;
			}),
			new Question("Somebody without a password commits in Alice's name", List.of("yes", "no", "no", "no"), server -> {
				try (Client stranger = new Client(server.port, "alice")) {
					return "alice".equals(rename(stranger));
				}
			}),
			new Question("Carol, who has a password and no rights, reads the library", List.of("yes", "yes", "no", "no"), server -> {
				try (Client carol = new Client(server.port, "carol", "secret")) {
					return Library.get(library(carol.session.openView()), "name") != null;
				}
			}),
			new Question("Bob, who may only read, changes the library", List.of("yes", "yes", "no", "no"), server -> {
				try (Client bob = new Client(server.port, "bob", "secret")) {
					rename(bob);
					return true;
				}
			}),
			new Question("Somebody without a password reads the library over REST", List.of("yes", "yes", "no", "no"), server -> {
				try (RestServer rest = new RestServer(server.repository, null)) {
					return rest.getLibrary(null, null).body().contains("City Library");
				}
			}),
			new Question("Carol reads the loans with a query in SQL, which is on by default", List.of("yes", "yes", "yes", "yes"), server -> {
				try (Client carol = new Client(server.port, "carol", "secret")) {
					CDOQuery query = carol.session.openView().createQuery("sql", "SELECT \"reader\" FROM \"Loan\"");
					query.setParameter("cdoObjectQuery", false);
					return query.getResult(String.class).contains("Dan");
				}
			}));

	private static boolean works(Attempt attempt, Server server) throws Exception {
		try {
			return attempt.at(server);
		} catch (NotAuthenticatedException | SignalProtocolDeactivatedException | RemoteException
				| NoPermissionException | CommitException e) {
			return false;
		}
	}

	private static String rename(Client client) throws Exception {
		CDOTransaction transaction = client.session.openTransaction();
		Library.set(library(transaction), "name", "Library of " + client.session.getUserID());
		return transaction.commit().getUserID();
	}

	private static final Map<String, Guard> GUARDS = new LinkedHashMap<>();

	static {
		GUARDS.put("No users", new Guard() {});
		GUARDS.put("User manager", new Guard() {

			@Override
			public void beforeOpening(IManagedContainer container, IRepository repository) {
				UserManager users = new UserManager();
				users.addUser("alice", "secret".toCharArray());
				users.addUser("bob", "secret".toCharArray());
				users.addUser("carol", "secret".toCharArray());
				repository.getSessionManager().setAuthenticator(users);
			}

		});
		GUARDS.put("Security manager", new Guard() {

			@Override
			public void beforeOpening(IManagedContainer container, IRepository repository) {
				Server.securityManager("/security").beforeOpening(container, repository);
				RealmTests.addPeople(SecurityManagerUtil.getSecurityManager(repository));
			}

		});
		GUARDS.put("Protector", new Protector());
	}

	@Test
	void theSameAttemptsAtFourDoors() throws Exception {
		List<String> lines = new ArrayList<>();
		lines.add("[cols=\"6,2,2,2,2\",options=\"header\"]");
		lines.add("|===");
		lines.add("| | " + String.join(" | ", GUARDS.keySet()));
		for (Question question : QUESTIONS) {
			List<String> answers = new ArrayList<>();
			for (Guard guard : GUARDS.values()) {
				try (Server server = new Server(memory(), guard, true)) {
					addLibrary(server);
					answers.add(works(question.attempt(), server) ? "yes" : "no");
				}
			}
			assertThat(answers).as(question.text()).isEqualTo(question.answers());
			lines.add("| " + question.text() + " | " + String.join(" | ", answers));
		}
		List<String> embedded = GUARDS.values().stream().map(guard -> canBeEmbedded(guard) ? "yes" : "no").toList();
		assertThat(embedded).containsExactly("yes", "yes", "no", "no");
		lines.add("| It can guard a repository inside the application | " + String.join(" | ", embedded));
		lines.add("|===");
		Path evidence = Files.createDirectories(Path.of(System.getProperty("fieldnotes.target", "target"), "evidence"));
		Files.write(evidence.resolve("comparison.adoc"), lines);
	}

	/** An embedded repository with the guard. */
	private static boolean canBeEmbedded(Guard guard) {
		IManagedContainer container = ContainerUtil.createInitializedContainer();
		CDOEmbeddedRepositoryConfig embedded = new CDOEmbeddedRepositoryConfig(Server.REPOSITORY) {

			@Override
			public IManagedContainer getContainer() {
				return container;
			}

			@Override
			public IStore createStore(IManagedContainer container) {
				return Server.createStore(memory(), false);
			}

			@Override
			public void initPackages(IRepository repository, List<EPackage> packages) {
				packages.add(Library.createPackage());
			}

			@Override
			public void initProperties(IManagedContainer container, Map<String, String> properties) {}

			@Override
			protected void activateRepository(IRepository repository) {
				guard.beforeStart(container, repository);
				super.activateRepository(repository);
			}

		};
		try {
			embedded.activate();
			guard.beforeOpening(container, embedded.getRepository());
			return true;
		} catch (UnsupportedOperationException | IllegalStateException e) { // "... are unsupported in Embedded CDO"
			assertThat(e).hasMessageContaining("unsupported in Embedded CDO");
			return false;
		} finally {
			container.deactivate();
		}
	}

}
