package org.nasdanika.sdk.fieldnotes.cdo.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Client.library;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Client.permission;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Server.memory;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Server.secured;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Server.securityManager;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import org.eclipse.emf.cdo.common.commit.CDOCommitInfo;
import org.eclipse.emf.cdo.common.security.CDOPermission;
import org.eclipse.emf.cdo.common.security.NoPermissionException;
import org.eclipse.emf.cdo.net4j.CDONet4jSession;
import org.eclipse.emf.cdo.security.Group;
import org.eclipse.emf.cdo.security.Realm;
import org.eclipse.emf.cdo.security.Role;
import org.eclipse.emf.cdo.security.User;
import org.eclipse.emf.cdo.server.security.ISecurityManager;
import org.eclipse.emf.cdo.transaction.CDOTransaction;
import org.eclipse.emf.cdo.util.CommitException;
import org.eclipse.emf.cdo.util.ValidationException;
import org.eclipse.emf.cdo.view.CDOQuery;
import org.eclipse.emf.cdo.view.CDOView;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.net4j.util.security.CredentialsUpdateOperation;
import org.eclipse.net4j.util.security.IPasswordCredentialsUpdate;
import org.eclipse.net4j.util.security.IPasswordCredentialsUpdateProvider;
import org.eclipse.net4j.util.security.PasswordCredentialsProvider;
import org.eclipse.net4j.util.security.PasswordCredentialsUpdate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.nasdanika.sdk.fieldnotes.support.TestedWith;

/**
 * The evidence for the note's part about the realm: its users, groups and roles, who changes them, and
 * what a client notices.
 */
@Timeout(60)
class RealmTests {

	// tag::people[]
	/** Alice works in the library, Bob visits it, and Carol has only just been registered. */
	static void addPeople(ISecurityManager security) {
		security.modify(realm -> { // <1>
			Group staff = realm.addGroup("Staff");
			staff.getRoles().add(realm.getRole(Role.NORMAL_OBJECTS_WRITER)); // <2>
			Group visitors = realm.addGroup("Visitors");
			visitors.getRoles().add(realm.getRole(Role.NORMAL_OBJECTS_READER));

			realm.addUser("alice", "secret").getGroups().add(staff);
			realm.addUser("bob", "secret").getGroups().add(visitors);
			realm.addUser("carol", "secret");
		}, true); // <3>
	}
	// end::people[]

	/** Alice commits a library with a book, which Dan has borrowed. */
	static void addLibrary(Server server) throws Exception {
		try (Client alice = new Client(server.port, "alice", "secret")) {
			EObject library = Library.create(alice.model, "Library", "name", "City Library");
			EObject book = Library.create(alice.model, "Book", "title", "SICP");
			Library.list(library, "books").add(book);
			Library.list(library, "loans").add(Library.create(alice.model, "Loan", "reader", "Dan", "book", book));
			CDOTransaction transaction = alice.session.openTransaction();
			transaction.createResource("/library").getContents().add(library);
			transaction.commit();
		}
	}

	private static void rename(CDONet4jSession session, String name) throws Exception {
		CDOTransaction transaction = session.openTransaction();
		Library.set(library(transaction), "name", name);
		transaction.commit();
	}

	static void await(BooleanSupplier condition) throws InterruptedException {
		for (int i = 0; i < 500 && !condition.getAsBoolean(); i++) {
			Thread.sleep(20);
		}
		assertThat(condition.getAsBoolean()).isTrue();
	}

	// tag::administrator[]
	private static Realm realm(CDOView view) {
		return (Realm) view.getResource("/security").getContents().get(0); // <1>
	}

	@Test
	void theAdministratorLooksAfterTheRealmAndNothingElse() throws Exception {
		try (Server server = secured(memory())) {
			assertThat(server.security().getRealm().getAllUsers())
				.extracting(User::getId)
				.containsExactly("Administrator"); // <2>
			try (Client administrator = new Client(server.port, "Administrator", "0000")) { // <3>
				CDOTransaction transaction = administrator.session.openTransaction();
				Realm realm = realm(transaction);
				realm.setPassword("Administrator", "a better one");
				User alice = realm.addUser("alice", "secret");
				alice.getRoles().add(realm.getRole(Role.NORMAL_OBJECTS_WRITER));
				transaction.commit();

				assertThatThrownBy(() -> {
					transaction.createResource("/library"); // <4>
					transaction.commit();
				}).isInstanceOf(NoPermissionException.class);
			}
			await(() -> server.security().getRealm().getUser("alice") != null);
			addLibrary(server);
		}
	}
	// end::administrator[]

	// tag::rights[]
	@Test
	void aWriterAReaderAndAStranger() throws Exception {
		try (Server server = secured(memory())) {
			addPeople(server.security());
			addLibrary(server);
			try (Client alice = new Client(server.port, "alice", "secret");
					Client bob = new Client(server.port, "bob", "secret");
					Client carol = new Client(server.port, "carol", "secret")) {
				rename(alice.session, "Central Library");

				EObject library = library(bob.session.openView());
				assertThat(permission(library)).isEqualTo(CDOPermission.READ);
				assertThat(Library.<String>get(library, "name")).isEqualTo("Central Library");
				assertThatThrownBy(() -> rename(bob.session, "Bob's")) // <1>
					.isInstanceOf(NoPermissionException.class)
					.hasMessageContaining("No permission to write Library");

				CDOView view = carol.session.openView();
				assertThat(view.hasResource("/library")).isTrue(); // <2>
				assertThatThrownBy(() -> library(view))
					.isInstanceOf(NoPermissionException.class)
					.hasMessageContaining("No permission to read CDOResource");
			}
		}
	}
	// end::rights[]

	// tag::live[]
	@Test
	void rightsChangeWhileAUserIsConnected() throws Exception {
		try (Server server = secured(memory())) {
			addPeople(server.security());
			addLibrary(server);
			try (Client bob = new Client(server.port, "bob", "secret")) {
				EObject library = library(bob.session.openView());
				assertThat(permission(library)).isEqualTo(CDOPermission.READ);

				server.security().modify(realm -> realm.getUser("bob").getGroups()
					.add(realm.getGroup("Staff")), true);
				await(() -> permission(library) == CDOPermission.WRITE); // <1>

				CDOTransaction transaction = bob.session.openTransaction();
				Library.set(library(transaction), "name", "Bob's");
				server.security().modify(realm -> realm.getUser("bob").getGroups()
					.remove(realm.getGroup("Staff")), true);
				assertThatThrownBy(transaction::commit) // <2>
					.isInstanceOf(CommitException.class)
					.hasMessageContaining("User bob is not allowed to write to Library");
			}
		}
	}

	@Test
	void aLockedUserStaysUntilTheSessionEnds() throws Exception {
		try (Server server = secured(memory())) {
			addPeople(server.security());
			addLibrary(server);
			try (Client bob = new Client(server.port, "bob", "secret")) {
				server.security().modify(realm -> realm.getUser("bob").setLocked(true), true);
				assertThatThrownBy(() -> new Client(server.port, "bob", "secret"))
					.isInstanceOf(RuntimeException.class);
				EObject library = library(bob.session.openView());
				assertThat(Library.<String>get(library, "name")).isEqualTo("City Library"); // <3>
			}
		}
	}
	// end::live[]

	// tag::keeps[]
	@Test
	void aRealmKeepsAnAdministrator() throws Exception {
		try (Server server = secured(memory())) {
			try (Client administrator = new Client(server.port, "Administrator", "0000")) {
				CDOTransaction transaction = administrator.session.openTransaction();
				Realm realm = realm(transaction);
				realm.removeUser("Administrator");
				assertThatThrownBy(transaction::commit)
					.isInstanceOf(ValidationException.class)
					.hasMessageContaining("Security realm has no administrative user");
			}
			server.security().modify(realm -> realm.removeUser("Administrator"), true); // <1>
			assertThat(server.security().getRealm().getAllUsers()).isEmpty();
		}
	}
	// end::keeps[]

	// tag::log[]
	@Test
	void theRealmHasAHistory() throws Exception {
		try (Server server = secured(memory())) {
			long before = server.repository.getTimeStamp();
			Thread.sleep(5);
			try (Client administrator = new Client(server.port, "Administrator", "0000")) {
				CDOTransaction transaction = administrator.session.openTransaction();
				Realm realm = realm(transaction);
				realm.addUser("alice", "secret");
				CDOCommitInfo commit = transaction.commit();
				assertThat(commit.getUserID()).isEqualTo("Administrator"); // <1>
				server.security().modify(r -> r.addUser("bob", "secret"), true);

				List<String> authors = new ArrayList<>();
				administrator.session.getCommitInfoManager()
					.getCommitInfos(commit.getBranch(), before, 0,
							info -> authors.add(info.getUserID()));
				assertThat(authors).containsExactlyInAnyOrder("Administrator", "CDO_SYSTEM"); // <2>

				CDOView then = administrator.session.openView(before);
				Realm realmThen = realm(then);
				assertThat(realmThen.getUser("alice")).isNull(); // <3>
			}
		}
	}
	// end::log[]

	// tag::passwords[]
	@Test
	void passwords() throws Exception {
		try (Server server = secured(memory())) {
			addPeople(server.security());
			server.security().modify(realm -> realm.getUser("bob").getRoles()
				.add(realm.getRole(Role.ALL_OBJECTS_READER)), true);
			var credentials = new NewPassword("bob", "secret", "sesame");
			try (Client bob = new Client(server.port, credentials, null)) {
				Realm realm = realm(bob.session.openView());
				assertThat(realm.getUser("alice").getGroups())
					.containsExactly(realm.getGroup("Staff"));
				assertThatThrownBy(() -> realm.getUser("alice").getPassword().getEncrypted()) // <1>
					.isInstanceOf(NoPermissionException.class);

				bob.session.changeServerPassword(); // <2>
			}
			User user = server.security().getRealm().getUser("bob");
			await(() -> "sesame".equals(user.getPassword().getEncrypted())); // <3>
			new Client(server.port, "bob", "sesame").close();
		}
	}
	// end::passwords[]

	private static final class NewPassword extends PasswordCredentialsProvider implements IPasswordCredentialsUpdateProvider {

		private final IPasswordCredentialsUpdate update;

		NewPassword(String user, String password, String newPassword) {
			super(user, password);
			update = new PasswordCredentialsUpdate(user, password, newPassword);
		}

		@Override
		public IPasswordCredentialsUpdate getCredentialsUpdate(String user, CredentialsUpdateOperation operation) {
			return update;
		}

		@Override
		public IPasswordCredentialsUpdate getCredentialsUpdate(String realm, String user, CredentialsUpdateOperation operation) {
			return update;
		}

	}

	// tag::sql[]
	@Test
	void sqlGoesPastTheSecurityManager() throws Exception {
		assertThat(loansForCarol(true)).containsExactly("Dan"); // <1>
		assertThatThrownBy(() -> loansForCarol(false)) // <2>
			.hasMessageContaining("Factory not found");
	}

	private static List<String> loansForCarol(boolean sql) throws Exception {
		try (Server server = new Server(memory(), securityManager("/security"), sql)) {
			addPeople(server.security());
			addLibrary(server);
			try (Client carol = new Client(server.port, "carol", "secret")) {
				CDOQuery query = carol.session.openView()
					.createQuery("sql", "SELECT \"reader\" FROM \"Loan\"");
				query.setParameter("cdoObjectQuery", false);
				return query.getResult(String.class);
			}
		}
	}
	// end::sql[]

	// tag::home[]
	@Test
	void aFolderOfOnesOwn() throws Exception {
		Server.Guard guard = securityManager("/security:home(/home)"); // <1>
		try (Server server = new Server(memory(), guard, false)) {
			Realm realm = server.security().getRealm();
			await(() -> realm.getRole("Home Folder /home") != null); // <2>
			server.security().modify(r -> r.addUser("bob", "secret"), true);
			await(() -> !realm.getUser("bob").getRoles().isEmpty()); // <3>
			try (Client bob = new Client(server.port, "bob", "secret")) {
				CDOTransaction transaction = bob.session.openTransaction();
				transaction.createResource("/home/bob/notes");
				transaction.commit();
				assertThatThrownBy(() -> transaction.createResource("/home/alice/notes"))
					.isInstanceOf(NoPermissionException.class);
			}
		}
	}
	// end::home[]

	@AfterAll
	static void testedWith() throws Exception {
		TestedWith.write(
				"The versions of the CDO and Net4j artifacts are those of the CDO BOM 4.37.0. EMF's are managed by the BOM of the Nasdanika SDK Runtime {runtime}, and the rest by the note.",
				CDOView.class,
				Realm.class,
				ISecurityManager.class,
				org.eclipse.emf.cdo.net4j.CDONet4jSession.class,
				org.eclipse.emf.cdo.server.IRepository.class,
				org.eclipse.emf.cdo.server.net4j.CDONet4jServerUtil.class,
				org.eclipse.emf.cdo.server.db.CDODBUtil.class,
				org.eclipse.emf.cdo.server.embedded.CDOEmbeddedRepositoryConfig.class,
				org.eclipse.emf.cdo.server.rest.CDORestService.class,
				org.eclipse.net4j.Net4jUtil.class,
				org.eclipse.net4j.util.security.IUserManager.class,
				org.h2.jdbcx.JdbcDataSource.class,
				org.eclipse.jetty.server.Server.class,
				EObject.class);
	}

}
