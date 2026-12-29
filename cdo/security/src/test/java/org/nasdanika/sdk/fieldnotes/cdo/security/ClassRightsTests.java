package org.nasdanika.sdk.fieldnotes.cdo.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.emf.cdo.common.security.CDOPermission.NONE;
import static org.eclipse.emf.cdo.common.security.CDOPermission.READ;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Client.library;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Client.permission;
import static org.nasdanika.sdk.fieldnotes.cdo.security.RealmTests.addLibrary;
import static org.nasdanika.sdk.fieldnotes.cdo.security.RealmTests.addPeople;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Server.memory;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Server.secured;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.eclipse.emf.cdo.common.security.CDOPermission;
import org.eclipse.emf.cdo.common.security.NoPermissionException;
import org.eclipse.emf.cdo.eresource.EresourcePackage;
import org.eclipse.emf.cdo.security.Access;
import org.eclipse.emf.cdo.security.PatternStyle;
import org.eclipse.emf.cdo.security.Permission;
import org.eclipse.emf.cdo.security.PermissionFilter;
import org.eclipse.emf.cdo.security.SecurityFactory;
import org.eclipse.emf.cdo.server.security.ISecurityManager;
import org.eclipse.emf.cdo.transaction.CDOTransaction;
import org.eclipse.emf.cdo.util.CommitException;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * The evidence for the note's part about rights that depend on the class of an object.
 */
@Timeout(60)
class ClassRightsTests {

	@AfterEach
	void unregister() {
		Library.unregister();
	}

	// tag::permissions[]
	private static final SecurityFactory SECURITY = SecurityFactory.eINSTANCE;

	private static PermissionFilter instancesOf(EPackage model, String name) {
		return SECURITY.createClassFilter((EClass) model.getEClassifier(name));
	}

	/** Says what is allowed: the resource, the library and the books. */
	private static Permission catalog(EPackage model, Access access) {
		return SECURITY.createFilterPermission(access, // <1>
				SECURITY.createResourceFilter("/library", PatternStyle.EXACT, true), // <2>
				SECURITY.createOrFilter(
						SECURITY.createPackageFilter(EresourcePackage.eINSTANCE), // <3>
						instancesOf(model, "Library"),
						instancesOf(model, "Book")));
	}

	/** Says what is not allowed: the loans. */
	private static Permission allButLoans(EPackage model, Access access) {
		return SECURITY.createFilterPermission(access,
				SECURITY.createResourceFilter("/library", PatternStyle.EXACT, true),
				SECURITY.createNotFilter(instancesOf(model, "Loan")));
	}

	private static void addUser(ISecurityManager security, String name, Permission permission) {
		security.modify(realm -> {
			realm.addRole(name).getPermissions().add(permission);
			realm.addUser(name, "secret").getRoles().add(realm.getRole(name));
		}, true);
	}
	// end::permissions[]

	// tag::hidden[]
	@Test
	void aLoanIsThereAndCannotBeRead() throws Exception {
		EPackage model = Library.register(); // <1>
		try (Server server = secured(memory())) {
			addPeople(server.security());
			addLibrary(server);
			addUser(server.security(), "visitor", catalog(model, Access.READ));
			try (Client visitor = new Client(server.port, "visitor", "secret")) {
				EObject library = library(visitor.session.openView());
				EObject book = Library.list(library, "books").get(0);
				assertThat(Library.<String>get(book, "title")).isEqualTo("SICP");

				List<EObject> loans = Library.list(library, "loans");
				assertThat(loans).hasSize(1); // <2>
				assertThat(permission(loans.get(0))).isEqualTo(NONE);
				assertThatThrownBy(() -> Library.get(loans.get(0), "reader"))
					.isInstanceOf(NoPermissionException.class);

				Path file = evidence("visitor.xmi");
				Resource copy = new XMIResourceImpl(URI.createFileURI(file.toString()));
				copy.getContents().add(EcoreUtil.copy(library)); // <3>
				copy.save(null);
				assertThat(Files.readString(file)).contains("<loans/>").doesNotContain("Dan");
			}
		}
	}
	// end::hidden[]

	private static Path evidence(String name) throws IOException {
		Path target = Path.of(System.getProperty("fieldnotes.target", "target")).toAbsolutePath();
		return Files.createDirectories(target.resolve("evidence")).resolve(name);
	}

	// tag::known[]
	@Test
	void theServerHasToKnowTheModel(@TempDir Path directory) throws Exception {
		String url = "jdbc:h2:file:" + directory.resolve("library").toString().replace('\\', '/');
		EPackage model = Library.register();
		try (Server server = secured(url)) {
			addPeople(server.security());
			addLibrary(server);
			addUser(server.security(), "allowed", catalog(model, Access.READ));
			addUser(server.security(), "forbidden", allButLoans(model, Access.READ));
			assertThat(rights(server, "allowed")).containsExactly(READ, NONE); // <1>
			assertThat(rights(server, "forbidden")).containsExactly(READ, NONE);
		}

		Library.unregister();
		try (Server server = secured(url)) { // <2>
			assertThat(rights(server, "allowed")).containsExactly(NONE, NONE); // <3>
			assertThat(rights(server, "forbidden")).containsExactly(READ, READ); // <4>
		}

		Library.register();
		try (Server server = secured(url)) {
			assertThat(rights(server, "allowed")).containsExactly(READ, NONE);
			assertThat(rights(server, "forbidden")).containsExactly(READ, NONE);
		}
	}

	/** What the user may do with a book and with a loan. */
	private static List<CDOPermission> rights(Server server, String user) {
		try (Client client = new Client(server.port, user, "secret")) {
			return List.of("Book", "Loan").stream()
				.map(name -> (EClass) client.model.getEClassifier(name))
				.map(eClass -> client.session.openView().queryInstances(eClass))
				.map(objects -> permission((EObject) objects.get(0)))
				.toList();
		}
	}
	// end::known[]

	// tag::add[]
	@Test
	void whoMayChangeAContainerMayAddToIt() throws Exception {
		EPackage model = Library.register();
		try (Server server = secured(memory())) {
			addPeople(server.security());
			addLibrary(server);
			addUser(server.security(), "cataloger", catalog(model, Access.WRITE));
			try (Client cataloger = new Client(server.port, "cataloger", "secret")) {
				CDOTransaction transaction = cataloger.session.openTransaction();
				List<EObject> loans = Library.list(library(transaction), "loans");
				loans.add(Library.create(cataloger.model, "Loan", "reader", "Eve"));
				transaction.commit(); // <1>

				EObject library = library(cataloger.session.openView());
				assertThat(permission(Library.list(library, "loans").get(1))).isEqualTo(NONE);

				loans.remove(0);
				assertThatThrownBy(transaction::commit) // <2>
					.isInstanceOf(CommitException.class)
					.hasMessageContaining("User cataloger is not allowed to detach Loan");
			}
		}
	}
	// end::add[]

}
