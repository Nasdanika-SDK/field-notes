package org.nasdanika.sdk.fieldnotes.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintWriter;
import java.time.LocalDate;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library;
import org.nasdanika.sdk.fieldnotes.terminal.library.LibraryCommand;
import org.nasdanika.sdk.fieldnotes.terminal.library.ProgramTerminal;

import dev.tamboui.widgets.form.ValidationResult;
import dev.tamboui.widgets.form.Validators;

/**
 * A few rows of the terminal for a while: a form under the prompt, and a bar that shows how far it is.
 */
class FormTests {

	private final Library town = Library.town(LocalDate.of(2027, 1, 4));

	/** A command as a shell would run it, with its output in the terminal too. */
	private CompletableFuture<Integer> library(VirtualTerminal person, String... words) {
		PrintWriter terminal = person.terminal().writer();
		terminal.println("$ library " + String.join(" ", words));
		terminal.flush();
		return VirtualTerminal.start(() -> LibraryCommand
				.commandLine(town, ProgramTerminal.of(person.terminal()))
				.setOut(new PrintWriter(terminal, true))
				.execute(words));
	}

	// tag::form[]
	@Test
	void theCommandAsksForWhatIsMissing() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(60, 10)) {
			CompletableFuture<Integer> exitCode = library(person, "lend", "origin"); // <1>
			person.await("Weeks");
			assertThat(person.screen().text()).contains("< On the Origin of Species >");

			person.type("\tbob\r"); // <2>
			person.await("There is no member bob");
			// end::form[]
			Evidence.picture("form", "library lend origin", person.screen());
			// tag::form[]
			person.type("\u007f\u007f\u007fben\r"); // <3>

			assertThat(exitCode.get(5, TimeUnit.SECONDS)).isZero();
			assertThat(person.screen().lines()).containsExactly( // <4>
					"$ library lend origin",
					"On the Origin of Species, for Ben Ortiz until 2027-01-25");
		}
	}
	// end::form[]

	@Test
	void whoeverLeavesHasBorrowedNothing() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(60, 10)) {
			CompletableFuture<Integer> exitCode = library(person, "lend");
			person.await("Weeks");
			person.type(VirtualTerminal.ESCAPE);
			assertThat(exitCode.get(5, TimeUnit.SECONDS)).isEqualTo(1);
			assertThat(person.screen().text()).isEqualTo("$ library lend");
			assertThat(town.books()).allMatch(book -> town.loan(book).isEmpty());
		}
	}

	// tag::range[]
	@Test
	void anEmptyFieldIsWithinAnyRange() {
		assertThat(Validators.range(1, 8).validate("9").isValid()).isFalse();
		assertThat(Validators.range(1, 8).validate("")).isEqualTo(ValidationResult.valid());
	}
	// end::range[]

	// tag::count[]
	@Test
	void whatHasHappenedGoesUpAndWhatHappensStays() throws Exception {
		town.lend(town.book("moby").orElseThrow(), town.member("ada").orElseThrow(), 3);
		try (VirtualTerminal person = new VirtualTerminal(60, 7)) {
			CompletableFuture<Integer> exitCode = library(person, "count", "--pause", "200");
			Screen middle = person.await("3 of 5"); // <1>
			// end::count[]
			Evidence.picture("count", "library count", middle);
			// tag::count[]
			assertThat(middle.lines()).startsWith(
					"$ library count --pause 200",
					"Moby-Dick is out", // <2>
					"Walden");

			assertThat(exitCode.get(5, TimeUnit.SECONDS)).isZero();
			assertThat(person.screen().lines()).containsExactly( // <3>
					"$ library count --pause 200",
					"Moby-Dick is out",
					"4 of 5 on the shelf");
		}
	}
	// end::count[]

}
