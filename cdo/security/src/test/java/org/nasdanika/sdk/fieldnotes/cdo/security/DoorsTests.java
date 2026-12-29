package org.nasdanika.sdk.fieldnotes.cdo.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Client.library;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Client.permission;
import static org.nasdanika.sdk.fieldnotes.cdo.security.RealmTests.addLibrary;
import static org.nasdanika.sdk.fieldnotes.cdo.security.RealmTests.addPeople;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Server.memory;
import static org.nasdanika.sdk.fieldnotes.cdo.security.Server.secured;

import org.eclipse.emf.cdo.common.security.CDOPermission;
import org.eclipse.emf.cdo.transaction.CDOTransaction;
import org.eclipse.emf.cdo.util.CommitException;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * The evidence for the note's parts about the repository protector and about REST.
 */
@Timeout(60)
class DoorsTests {

	// tag::protected[]
	@Test
	void theApplicationDecides() throws Exception {
		try (Server server = new Server(memory(), new Protector(), false)) {
			addLibrary(server);
			assertThatThrownBy(() -> new Client(server.port, "alice", "guess"))
				.isInstanceOf(RuntimeException.class);
			try (Client bob = new Client(server.port, "bob", "secret");
					Client dan = new Client(server.port, "Dan", "secret")) {
				assertThat(permission(loan(bob))).isEqualTo(CDOPermission.NONE);
				assertThat(permission(loan(dan))).isEqualTo(CDOPermission.READ); // <1>

				CDOTransaction transaction = dan.session.openTransaction();
				Library.set(library(transaction), "name", "Dan's Library");
				transaction.commit(); // <2>
				Library.list(library(transaction), "loans")
					.add(Library.create(dan.model, "Loan", "reader", "Dan"));
				assertThatThrownBy(transaction::commit) // <3>
					.isInstanceOf(CommitException.class)
					.hasMessageContaining("User Dan is not allowed to attach Loan");
			}
		}
	}

	private static EObject loan(Client client) {
		return Library.list(library(client.session.openView()), "loans").get(0);
	}
	// end::protected[]

	// tag::rest[]
	@Test
	void restHasADoorOfItsOwn() throws Exception {
		try (Server server = secured(memory())) {
			addPeople(server.security());
			addLibrary(server);
			try (RestServer rest = new RestServer(server.repository, null)) {
				assertThat(rest.getLibrary("alice", "secret").statusCode()).isEqualTo(403); // <1>
			}
			var users = new RestServer.BasicAuthentication(server.security()); // <2>
			try (RestServer rest = new RestServer(server.repository, users)) {
				assertThat(rest.getLibrary(null, null).statusCode()).isEqualTo(401);
				assertThat(rest.getLibrary("alice", "guess").statusCode()).isEqualTo(401);
				assertThat(rest.getLibrary("alice", "secret").body()).contains("City Library");
				assertThat(rest.getLibrary("carol", "secret").body()) // <3>
					.doesNotContain("City Library");
			}
		}
	}
	// end::rest[]

}
