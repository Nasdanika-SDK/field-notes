package org.nasdanika.sdk.fieldnotes.cdo.authentication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.eclipse.emf.cdo.common.commit.CDOCommitInfo;
import org.eclipse.emf.cdo.server.ISession;
import org.eclipse.emf.cdo.transaction.CDOTransaction;
import org.eclipse.net4j.util.lifecycle.LifecycleUtil;
import org.eclipse.net4j.util.security.FileUserManager;
import org.eclipse.net4j.util.security.NotAuthenticatedException;
import org.eclipse.net4j.util.security.PasswordCredentialsProvider;
import org.eclipse.net4j.util.security.UserManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.nasdanika.sdk.fieldnotes.support.TestedWith;

/**
 * The evidence for the note's first part: who a user is, for a server without users, with a user
 * manager, and with an authenticator of one's own.
 */
@Timeout(60)
class UsersTests {

	/** Commits an empty resource. */
	static CDOCommitInfo commit(Client client) throws Exception {
		CDOTransaction transaction = client.session.openTransaction();
		try {
			transaction.createResource("/resource-" + UUID.randomUUID());
			return transaction.commit();
		} finally {
			transaction.close();
		}
	}

	// tag::nobody[]
	@Test
	void aServerWithoutUsersBelievesEverybody() throws Exception {
		try (Server server = new Server(null)) {
			try (Client nobody = new Client(server.port, null, null, false)) {
				assertThat(commit(nobody).getUserID()).isNull();
			}
			try (Client stranger = new Client(server.port, null, "alice", false)) {
				assertThat(commit(stranger).getUserID()).isEqualTo("alice"); // <1>
			}
		}
	}
	// end::nobody[]

	// tag::manager[]
	@Test
	void aUserManagerAsksForAPassword() throws Exception {
		UserManager users = new UserManager(); // <1>
		users.addUser("alice", "secret".toCharArray());
		try (Server server = new Server(users)) {
			try (Client alice = new Client(server.port, "alice", "secret")) {
				assertThat(alice.session.getUserID()).isEqualTo("alice");
				assertThat(commit(alice).getUserID()).isEqualTo("alice"); // <2>
			}
			var credentials = new PasswordCredentialsProvider("alice", "secret");
			try (Client alice = new Client(server.port, credentials, "bob", false)) {
				assertThat(commit(alice).getUserID()).isEqualTo("alice"); // <3>
			}
			assertThatThrownBy(() -> new Client(server.port, "alice", "guess"))
				.isInstanceOf(NotAuthenticatedException.class);
			assertThatThrownBy(() -> new Client(server.port, "carol", "secret"))
				.isInstanceOf(NotAuthenticatedException.class);
			assertThatThrownBy(() -> new Client(server.port, null, "alice", false)) // <4>
				.isInstanceOf(NotAuthenticatedException.class);
		}
	}
	// end::manager[]

	// tag::removed[]
	@Test
	void whoIsInStaysIn() throws Exception {
		UserManager users = new UserManager();
		users.addUser("alice", "secret".toCharArray());
		try (Server server = new Server(users);
				Client alice = new Client(server.port, "alice", "secret")) {
			users.removeUser("alice");
			assertThat(commit(alice).getUserID()).isEqualTo("alice"); // <1>

			for (ISession session : server.repository.getSessionManager().getSessions()) {
				if ("alice".equals(session.getUserID())) {
					session.close(); // <2>
				}
			}
			assertThat(LifecycleUtil.waitForInactive(alice.session, 10_000)).isTrue();
		}
	}
	// end::removed[]

	// tag::file[]
	@Test
	void usersInAFile(@TempDir Path directory) throws Exception {
		Path file = directory.resolve("users.properties");
		Files.writeString(file, """
				# The people of the library
				alice = secret
				""");
		FileUserManager users = new FileUserManager(); // <1>
		users.setFileName(file.toString());
		try (Server server = new Server(users)) {
			new Client(server.port, "alice", "secret").close();

			Files.writeString(file, "bob = secret");
			assertThatThrownBy(() -> new Client(server.port, "bob", "secret")) // <2>
				.isInstanceOf(NotAuthenticatedException.class);

			users.addUser("carol", "sesame".toCharArray()); // <3>
			new Client(server.port, "carol", "sesame").close();
			assertThat(Files.readString(file))
				.contains("alice=secret", "carol=sesame") // <4>
				.doesNotContain("bob", "The people of the library");
		}
	}
	// end::file[]

	// tag::own[]
	@Test
	void usersOfOnesOwn() throws Exception {
		HashedUsers users = new HashedUsers("root");
		users.add("alice", "secret");
		users.add("root", "toor");
		try (Server server = new Server(users)) {
			var credentials = new NewPassword("alice", "secret", "sesame");
			try (Client alice = new Client(server.port, credentials, null, false)) {
				alice.session.changeServerPassword(); // <1>
			}
			assertThatThrownBy(() -> new Client(server.port, "alice", "secret"))
				.isInstanceOf(NotAuthenticatedException.class);
			new Client(server.port, "alice", "sesame").close();
		}
	}
	// end::own[]

	@Test
	void aUserManagerDoesNotLetUsersChangePasswords() throws Exception {
		UserManager users = new UserManager();
		users.addUser("alice", "secret".toCharArray());
		try (Server server = new Server(users);
				Client alice = new Client(server.port, new NewPassword("alice", "secret", "sesame"), null, false)) {
			assertThatThrownBy(alice.session::changeServerPassword)
				.hasMessageContaining("Current authenticator does not permit password updates");
		}
	}

	@AfterAll
	static void testedWith() throws Exception {
		TestedWith.write(
				"The versions of the CDO and Net4j artifacts are those of the CDO BOM 4.37.0. EMF's are managed by the BOM of the Nasdanika SDK Runtime {runtime}, and the rest by the note.",
				org.eclipse.emf.cdo.view.CDOView.class,
				org.eclipse.emf.cdo.net4j.CDONet4jSession.class,
				org.eclipse.emf.cdo.server.IRepository.class,
				org.eclipse.emf.cdo.server.net4j.CDONet4jServerUtil.class,
				org.eclipse.emf.cdo.server.db.CDODBUtil.class,
				org.eclipse.emf.cdo.server.rest.CDORestService.class,
				org.eclipse.net4j.Net4jUtil.class,
				org.eclipse.net4j.tcp.TCPUtil.class,
				UserManager.class,
				org.h2.jdbcx.JdbcDataSource.class,
				org.eclipse.jetty.server.Server.class,
				org.eclipse.emf.ecore.EObject.class);
	}

}
