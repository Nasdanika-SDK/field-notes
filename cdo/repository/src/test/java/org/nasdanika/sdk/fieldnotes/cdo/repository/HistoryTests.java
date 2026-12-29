package org.nasdanika.sdk.fieldnotes.cdo.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nasdanika.sdk.fieldnotes.cdo.repository.RepositoryTests.addLibrary;
import static org.nasdanika.sdk.fieldnotes.cdo.repository.RepositoryTests.library;
import static org.nasdanika.sdk.fieldnotes.cdo.repository.RepositoryTests.memory;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.emf.cdo.common.branch.CDOBranch;
import org.eclipse.emf.cdo.common.commit.CDOCommitInfo;
import org.eclipse.emf.cdo.net4j.CDONet4jSession;
import org.eclipse.emf.cdo.transaction.CDOTransaction;
import org.eclipse.emf.cdo.view.CDOView;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.spi.cdo.DefaultCDOMerger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import io.opentelemetry.api.OpenTelemetry;

/**
 * The evidence for the note's part about history and branches.
 */
@Timeout(60)
class HistoryTests {

	private static final OpenTelemetry NOOP = OpenTelemetry.noop();

	// tag::history[]
	@Test
	void theModelAsItWas() throws Exception {
		EPackage model = Library.createPackage();
		try (Server server = new Server(memory(), NOOP);
				Client client = new Client(server.port, model, NOOP)) {
			CDOCommitInfo created = addLibrary(client, model);

			CDOTransaction transaction = client.session.openTransaction();
			Library.set(library(transaction), "name", "Central Library");
			transaction.setCommitComment("Renamed after the merger");
			transaction.commit();

			CDOView past = client.session.openView(created.getTimeStamp()); // <1>
			assertThat(Library.<String>get(library(past), "name")).isEqualTo("City Library");

			List<String> comments = new ArrayList<>();
			client.session.getCommitInfoManager().getCommitInfos( // <2>
					client.session.getBranchManager().getMainBranch(),
					created.getTimeStamp(),
					CDOBranch.UNSPECIFIED_DATE,
					commit -> comments.add(commit.getComment()));
			assertThat(comments).containsExactlyInAnyOrder(null, "Renamed after the merger");
		}
	}
	// end::history[]

	// tag::branch[]
	@Test
	void aBranchAndAMerge() throws Exception {
		EPackage model = Library.createPackage();
		try (Server server = new Server(memory(), NOOP);
				Client client = new Client(server.port, model, NOOP)) {
			addLibrary(client, model);
			CDONet4jSession session = client.session;

			CDOBranch review = session.getBranchManager().getMainBranch().createBranch("review"); // <1>
			CDOTransaction proposal = session.openTransaction(review);
			EObject added = Library.create(model, "Book", "title", "TAOCP", "copies", 1);
			Library.books(library(proposal)).add(added);
			proposal.commit();

			CDOTransaction main = session.openTransaction();
			EObject library = library(main);
			Library.set(library, "name", "Central Library");
			main.commit();
			assertThat(Library.books(library)).hasSize(1); // <2>

			main.merge(review, new DefaultCDOMerger.PerFeature.ManyValued()); // <3>
			main.commit();
			assertThat(Library.books(library)).hasSize(2);
			assertThat(Library.<String>get(library, "name")).isEqualTo("Central Library"); // <4>
		}
	}
	// end::branch[]

}
