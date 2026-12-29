package org.nasdanika.sdk.fieldnotes.cdo.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.eclipse.emf.cdo.common.commit.CDOCommitInfo;
import org.eclipse.emf.cdo.eresource.CDOResource;
import org.eclipse.emf.cdo.transaction.CDOTransaction;
import org.eclipse.emf.cdo.util.ConcurrentAccessException;
import org.eclipse.emf.cdo.view.CDOView;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.nasdanika.sdk.fieldnotes.support.TestedWith;

import io.opentelemetry.api.OpenTelemetry;

/**
 * The evidence for the note's first part: a server in memory and on disk, clients, transactions,
 * updates and conflicts.
 */
@Timeout(60)
class RepositoryTests {

	private static final OpenTelemetry NOOP = OpenTelemetry.noop();

	// tag::memory[]
	static String memory() {
		return "jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1"; // <1>
	}
	// end::memory[]

	/** Commits a library with a book. */
	static CDOCommitInfo addLibrary(Client client, EPackage model) throws Exception {
		CDOTransaction transaction = client.session.openTransaction();
		try {
			EObject library = Library.create(model, "Library", "name", "City Library");
			Library.books(library).add(Library.create(model, "Book", "title", "SICP", "copies", 2));
			transaction.createResource("/library").getContents().add(library);
			return transaction.commit();
		} finally {
			transaction.close();
		}
	}

	/** The library in a view. */
	static EObject library(CDOView view) {
		return view.getResource("/library").getContents().get(0);
	}

	// tag::first[]
	@Test
	void whatOneClientCommitsAnotherReads() throws Exception {
		EPackage model = Library.createPackage();
		try (Server server = new Server(memory(), NOOP);
				Client writer = new Client(server.port, model, NOOP)) {
			CDOTransaction transaction = writer.session.openTransaction(); // <1>
			CDOResource resource = transaction.createResource("/library");
			EObject library = Library.create(model, "Library", "name", "City Library");
			Library.books(library).add(Library.create(model, "Book", "title", "SICP", "copies", 2));
			resource.getContents().add(library);
			transaction.commit(); // <2>

			try (Client reader = new Client(server.port, Library.createPackage(), NOOP)) { // <3>
				CDOView view = reader.session.openView();
				EObject found = view.getResource("/library").getContents().get(0);
				assertThat(Library.<String>get(found, "name")).isEqualTo("City Library");
				assertThat(Library.books(found)).hasSize(1); // <4>

				EClass type = Library.books(found).get(0).eClass();
				List<EObject> books = view.queryInstances(type); // <5>
				assertThat(books)
					.extracting(book -> Library.<String>get(book, "title"))
					.containsExactly("SICP");
			}
		}
	}
	// end::first[]

	// tag::update[]
	@Test
	void aViewFollowsTheRepository() throws Exception {
		EPackage model = Library.createPackage();
		try (Server server = new Server(memory(), NOOP);
				Client writer = new Client(server.port, model, NOOP)) {
			addLibrary(writer, model);
			try (Client reader = new Client(server.port, Library.createPackage(), NOOP)) {
				CDOView view = reader.session.openView();
				EObject seen = library(view);
				assertThat(Library.<String>get(seen, "name")).isEqualTo("City Library");

				CDOTransaction transaction = writer.session.openTransaction();
				Library.set(library(transaction), "name", "Central Library");
				CDOCommitInfo commit = transaction.commit();

				assertThat(view.waitForUpdate(commit.getTimeStamp(), 10_000)).isTrue(); // <1>
				assertThat(Library.<String>get(seen, "name")).isEqualTo("Central Library"); // <2>
			}
		}
	}

	@Test
	void theSecondOfTwoConflictingCommitsFails() throws Exception {
		EPackage model = Library.createPackage();
		try (Server server = new Server(memory(), NOOP);
				Client client = new Client(server.port, model, NOOP)) {
			addLibrary(client, model);
			CDOTransaction first = client.session.openTransaction();
			CDOTransaction second = client.session.openTransaction();
			Library.set(library(first), "name", "First");
			Library.set(library(second), "name", "Second");
			first.commit();
			assertThatThrownBy(second::commit).isInstanceOf(ConcurrentAccessException.class); // <3>
			second.rollback();
			assertThat(Library.<String>get(library(second), "name")).isEqualTo("First");
		}
	}
	// end::update[]

	// tag::disk[]
	@Test
	void aRepositoryOnDiskSurvivesARestart(@TempDir Path directory) throws Exception {
		String url = "jdbc:h2:file:" + directory.resolve("library").toString().replace('\\', '/'); // <1>
		EPackage model = Library.createPackage();
		try (Server server = new Server(url, NOOP);
				Client client = new Client(server.port, model, NOOP)) {
			addLibrary(client, model);
		}
		try (Server server = new Server(url, NOOP);
				Client client = new Client(server.port, Library.createPackage(), NOOP)) { // <2>
			CDOView view = client.session.openView();
			assertThat(Library.<String>get(library(view), "name")).isEqualTo("City Library");
		}
	}
	// end::disk[]

	@AfterAll
	static void testedWith() throws Exception {
		TestedWith.write(
				"The versions of the CDO and Net4j artifacts are those of the CDO BOM 4.37.0. EMF's and OpenTelemetry's are managed by the BOM of the Nasdanika SDK Runtime {runtime}, and the rest by the note.",
				CDOView.class,
				org.eclipse.emf.cdo.common.CDOCommonView.class,
				org.eclipse.emf.cdo.net4j.CDONet4jSession.class,
				org.eclipse.emf.cdo.server.IRepository.class,
				org.eclipse.emf.cdo.server.net4j.CDONet4jServerUtil.class,
				org.eclipse.emf.cdo.server.db.CDODBUtil.class,
				org.eclipse.emf.cdo.server.embedded.CDOEmbeddedRepositoryConfig.class,
				org.eclipse.emf.cdo.server.rest.CDORestService.class,
				org.eclipse.emf.cdo.server.rest.jetty.CDORestJettyHandler.class,
				org.eclipse.net4j.Net4jUtil.class,
				org.eclipse.net4j.tcp.TCPUtil.class,
				org.eclipse.net4j.db.h2.H2Adapter.class,
				org.h2.jdbcx.JdbcDataSource.class,
				org.eclipse.jetty.server.Server.class,
				org.eclipse.core.runtime.IProgressMonitor.class,
				org.eclipse.core.runtime.IExtensionRegistry.class,
				EObject.class,
				OpenTelemetry.class,
				io.opentelemetry.sdk.OpenTelemetrySdk.class);
	}

}
