package org.nasdanika.sdk.fieldnotes.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library;
import org.nasdanika.sdk.fieldnotes.terminal.library.LibraryCommand;
import org.nasdanika.sdk.fieldnotes.terminal.library.ProgramTerminal;

/**
 * A prompt: the program stays, and takes one command after another.
 */
class DeskTests {

	private final Library town = Library.town(LocalDate.of(2027, 1, 4));

	private CompletableFuture<Integer> desk(VirtualTerminal person) {
		return VirtualTerminal.start(() -> LibraryCommand
				.commandLine(town, ProgramTerminal.of(person.terminal()))
				.execute("desk"));
	}

	/** Waits for an empty prompt, as a person does, and types. */
	private static void say(VirtualTerminal person, String keys) throws InterruptedException {
		person.await(() -> person.screen().text().endsWith("desk>"), "a prompt");
		person.type(keys);
	}

	// tag::desk[]
	@Test
	void oneCommandAfterAnother() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(72, 14)) { // <1>
			CompletableFuture<Integer> desk = desk(person);
			say(person, "lend o\ta\t\r"); // <2>
			person.await("On the Origin of Species, for Ada Marsh");
			say(person, "lend origin ben\r");
			person.await("There is none on the shelf"); // <3>
			say(person, "lent origin ben\r");
			person.await("Unmatched arguments"); // <4>
			say(person, VirtualTerminal.UP_AT_A_PROMPT.repeat(2)); // <5>
			person.await(
					() -> person.screen().lines().getLast().startsWith("desk> lend origin ben"),
					"history");
			person.type(VirtualTerminal.CTRL_C); // <6>
			say(person, "exit\r");
			assertThat(desk.get(5, TimeUnit.SECONDS)).isZero();
		}
	}
	// end::desk[]

	@Test
	void aTranscript() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(72, 14)) {
			CompletableFuture<Integer> desk = desk(person);
			say(person, "lend o\ta\t\r");
			person.await("for Ada Marsh");
			say(person, "books\r");
			person.await("The War of the Worlds");
			say(person, "lend origin ben\r");
			person.await("There is none on the shelf");
			person.await(() -> person.screen().text().endsWith("desk>"), "a prompt");
			Evidence.picture("desk", "library desk", person.screen());
			say(person, "exit\r");
			assertThat(desk.get(5, TimeUnit.SECONDS)).isZero();
		}
	}

	@Test
	void aScreenAndAFormAtTheDesk() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(72, 14)) {
			CompletableFuture<Integer> desk = desk(person);
			say(person, "screen\r");
			person.await("Lewis Carroll");
			person.type("q");
			say(person, "lend origin\r");
			person.await("Weeks");
			person.type("\tben\r");
			person.await("for Ben Ortiz until 2027-01-25");
			say(person, "exit\r");
			assertThat(desk.get(5, TimeUnit.SECONDS)).isZero();
		}
	}

	@Test
	void endOfInputIsTheEndOfTheDesk() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(72, 14)) {
			CompletableFuture<Integer> desk = desk(person);
			say(person, "\u0004"); // Ctrl+D
			assertThat(desk.get(5, TimeUnit.SECONDS)).isZero();
		}
	}

}
