package org.nasdanika.sdk.fieldnotes.cdo.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.eclipse.emf.cdo.net4j.CDONet4jSession;
import org.eclipse.emf.cdo.transaction.CDOTransaction;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.nasdanika.sdk.fieldnotes.support.RecordedTelemetry;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;

/**
 * The evidence for the note's part about a repository inside the application.
 */
@Timeout(60)
class EmbeddedTests {

	// tag::workspace[]
	@Test
	void oneCommitSavesTheWholeResourceSet(@TempDir Path directory) throws Exception {
		Path file = directory.resolve("workspace");
		EPackage model = Library.createPackage();
		try (Embedded embedded = new Embedded(file, model, OpenTelemetry.noop())) {
			CDONet4jSession session = embedded.openClientSession();
			CDOTransaction transaction = session.openTransaction(new ResourceSetImpl()); // <1>
			EObject library = Library.create(model, "Library", "name", "Home");
			EObject book = Library.create(model, "Book", "title", "SICP", "copies", 1);
			Library.books(library).add(book);
			transaction.createResource("/libraries/home").getContents().add(library);
			EObject readingList = Library.create(model, "ReadingList", "name", "Winter");
			Library.books(readingList).add(book);
			transaction.createResource("/lists/winter").getContents().add(readingList);
			transaction.commit(); // <2>
			assertThat(transaction.isDirty()).isFalse();

			Library.set(book, "copies", 2); // <3>
			Library.set(readingList, "name", "Spring");
			assertThat(transaction.isDirty()).isTrue();
			assertThat(transaction.getChangeSetData().getChangedObjects()).hasSize(2);
			transaction.commit();

			Library.set(book, "copies", 3);
			transaction.rollback(); // <4>
			assertThat(Library.<Integer>get(book, "copies")).isEqualTo(2);
		}
		try (Stream<Path> files = Files.list(directory)) {
			assertThat(files.map(path -> path.getFileName().toString()))
				.containsExactly("workspace.mv.db"); // <5>
		}

		try (Embedded embedded = new Embedded(file, Library.createPackage(), OpenTelemetry.noop())) {
			CDONet4jSession session = embedded.openClientSession();
			CDOTransaction transaction = session.openTransaction(new ResourceSetImpl());
			EObject readingList = transaction.getResource("/lists/winter").getContents().get(0);
			assertThat(Library.<String>get(readingList, "name")).isEqualTo("Spring");
			EObject book = Library.books(readingList).get(0); // <6>
			assertThat(Library.<Integer>get(book, "copies")).isEqualTo(2);
			Library.set(book, "copies", 3);
			transaction.commit();
		}
	}
	// end::workspace[]

	// tag::export[]
	@Test
	void theModelsCanLeave(@TempDir Path directory) throws Exception {
		EPackage model = Library.createPackage();
		Path target = directory.resolve("home.xmi");
		try (Embedded embedded = new Embedded(directory.resolve("workspace"), model, OpenTelemetry.noop())) {
			CDONet4jSession session = embedded.openClientSession();
			CDOTransaction transaction = session.openTransaction();
			EObject library = Library.create(model, "Library", "name", "Home");
			transaction.createResource("/home").getContents().add(library);
			transaction.commit();

			ResourceSet files = new ResourceSetImpl();
			files.getResourceFactoryRegistry().getExtensionToFactoryMap()
				.put("xmi", new XMIResourceFactoryImpl());
			Resource export = files.createResource(URI.createFileURI(target.toString()));
			export.getContents().addAll(EcoreUtil.copyAll(transaction.getResource("/home").getContents()));
			export.save(null);
		}
		assertThat(Files.readString(target)).contains("name=\"Home\"");
	}
	// end::export[]

	// tag::trace[]
	@Test
	void theTraceIsTheSameInsideTheApplication(@TempDir Path directory) throws Exception {
		EPackage model = Library.createPackage();
		try (RecordedTelemetry telemetry = new RecordedTelemetry()) {
			OpenTelemetry application = telemetry.service("application");
			try (Embedded embedded = new Embedded(directory.resolve("workspace"), model, application)) {
				CDONet4jSession session = embedded.openClientSession();
				CDOTransaction transaction = session.openTransaction();
				transaction.createResource("/home").getContents().add(Library.create(model, "Library", "name", "Home"));
				telemetry.reset();
				Span save = application.getTracer("test").spanBuilder("save").startSpan();
				try (Scope scope = save.makeCurrent()) {
					transaction.commit();
				} finally {
					save.end();
				}
				telemetry.await(spans -> spans.stream().anyMatch(span -> span.getName().equals("save")));
				assertThat(telemetry.spans()).extracting(span -> span.getTraceId()).containsOnly(save.getSpanContext().getTraceId());
				RecordedTelemetry.write("embedded", telemetry.spans());
			}
		}
	}
	// end::trace[]

}
