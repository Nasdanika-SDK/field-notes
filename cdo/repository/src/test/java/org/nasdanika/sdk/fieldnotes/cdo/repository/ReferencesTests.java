package org.nasdanika.sdk.fieldnotes.cdo.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nasdanika.sdk.fieldnotes.cdo.repository.RepositoryTests.addLibrary;
import static org.nasdanika.sdk.fieldnotes.cdo.repository.RepositoryTests.library;
import static org.nasdanika.sdk.fieldnotes.cdo.repository.RepositoryTests.memory;

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.emf.cdo.eresource.CDOResource;
import org.eclipse.emf.cdo.transaction.CDOTransaction;
import org.eclipse.emf.cdo.util.CDOUtil;
import org.eclipse.emf.cdo.view.CDOView;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import io.opentelemetry.api.OpenTelemetry;

/**
 * The evidence for the note's part about models that are partly in files and partly in a repository.
 */
@Timeout(60)
class ReferencesTests {

	private static final OpenTelemetry NOOP = OpenTelemetry.noop();

	private static ResourceSet resourceSet(EPackage model) {
		ResourceSet resourceSet = new ResourceSetImpl();
		resourceSet.getPackageRegistry().put(model.getNsURI(), model);
		resourceSet.getResourceFactoryRegistry().getExtensionToFactoryMap().put("xmi", new XMIResourceFactoryImpl());
		return resourceSet;
	}

	private static URI evidence(String name) throws Exception {
		Path evidence = Files.createDirectories(Path.of(System.getProperty("fieldnotes.target", "target"), "evidence"));
		return URI.createFileURI(evidence.resolve(name).toAbsolutePath().toString());
	}

	// tag::local[]
	@Test
	void aFileRefersToTheRepository() throws Exception {
		URI file = evidence("reading-list.xmi");
		EPackage model = Library.createPackage();
		try (Server server = new Server(memory(), NOOP);
				Client client = new Client(server.port, model, NOOP)) {
			addLibrary(client, model);

			ResourceSet resourceSet = resourceSet(model);
			CDOView view = client.session.openView(resourceSet); // <1>
			EObject readingList = Library.create(model, "ReadingList", "name", "Winter");
			Library.books(readingList).add(Library.books(library(view)).get(0)); // <2>
			Resource resource = resourceSet.createResource(file);
			resource.getContents().add(readingList);
			resource.save(null);

			ResourceSet another = resourceSet(model);
			client.session.openView(another); // <3>
			EObject loaded = another.getResource(file, true).getContents().get(0);
			EObject book = Library.books(loaded).get(0); // <4>
			assertThat(Library.<String>get(book, "title")).isEqualTo("SICP");
			assertThat(CDOUtil.isCDOObject(book)).isTrue();
			assertThat(book.eResource()).isInstanceOf(CDOResource.class);
		}
	}
	// end::local[]

	// tag::uri[]
	@Test
	void aUriOpensASession() throws Exception {
		EPackage model = Library.createPackage();
		try (Server server = new Server(memory(), NOOP);
				Client client = new Client(server.port, model, NOOP)) {
			addLibrary(client, model);
			ResourceSet resourceSet = resourceSet(model);
			URI uri = URI.createURI("cdo.net4j.tcp://localhost:" + server.port + "/library/library"); // <1>
			Resource resource = resourceSet.getResource(uri, true);
			try {
				assertThat(Library.<String>get(resource.getContents().get(0), "name"))
					.isEqualTo("City Library");
			} finally {
				CDOUtil.getSession(resource).close(); // <2>
			}
		}
	}
	// end::uri[]

	// tag::external[]
	@Test
	void theRepositoryRefersToAFile() throws Exception {
		EPackage model = Library.createPackage();
		URI elsewhere = URI.createURI("https://example.org/diary.xmi");
		try (Server server = new Server(memory(), NOOP);
				Client client = new Client(server.port, model, NOOP)) {
			ResourceSet resourceSet = resourceSet(model);
			CDOTransaction transaction = client.session.openTransaction(resourceSet);
			EObject diary = Library.create(model, "Book", "title", "Diary", "copies", 1);
			resourceSet.createResource(elsewhere).getContents().add(diary);
			EObject readingList = Library.create(model, "ReadingList", "name", "Winter");
			transaction.createResource("/list").getContents().add(readingList);
			Library.books(readingList).add(diary); // <1>
			transaction.commit();

			ResourceSet another = resourceSet(model);
			CDOView view = client.session.openView(another);
			EObject loaded = view.getResource("/list").getContents().get(0);
			Resource provided = another.createResource(elsewhere); // <2>
			EObject now = Library.create(model, "Book", "title", "Diary, as it is now", "copies", 1);
			provided.getContents().add(now);
			assertThat(Library.books(loaded)).containsExactly(now);
		}
	}
	// end::external[]

}
