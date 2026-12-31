package org.nasdanika.sdk.fieldnotes.terminal;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.nasdanika.sdk.fieldnotes.terminal.shelf.Shelf;

import dev.tamboui.backend.jline3.JLineBackend;
import dev.tamboui.tui.TuiConfig;
import dev.tamboui.tui.bindings.BindingSets;
import dev.tamboui.tui.bindings.Bindings;

/**
 * A program with TamboUI alone, and the keys that mean something in it.
 */
class ShelfTests {

	private static CompletableFuture<Void> shelf(VirtualTerminal person, Bindings bindings) {
		return VirtualTerminal.start(() -> {
			new Shelf() {

				@Override
				protected TuiConfig configure() {
					return TuiConfig.builder()
							.backend(new JLineBackend(person.terminal()))
							.bindings(bindings)
							.build();
				}

			}.run();
			return null;
		});
	}

	@Test
	void aProgramOfThirtyLines() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(50, 7)) {
			CompletableFuture<Void> end = shelf(person, BindingSets.standard());
			person.await("You look at Walden");
			person.type(VirtualTerminal.DOWN);
			person.await("You look at Moby-Dick");
			Evidence.picture("shelf", "shelf", person.screen());
			person.type("q");
			end.get(5, TimeUnit.SECONDS);
		}
	}

	// tag::bindings[]
	@Test
	void theSameProgramForOtherHands() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(50, 7)) {
			CompletableFuture<Void> end = shelf(person, BindingSets.vim()); // <1>
			person.await("You look at Walden");
			person.type("jj"); // <2>
			person.await("You look at The War of the Worlds");
			person.type("k");
			person.await("You look at Moby-Dick");
			person.type("q");
			end.get(5, TimeUnit.SECONDS);
		}
	}
	// end::bindings[]

}
