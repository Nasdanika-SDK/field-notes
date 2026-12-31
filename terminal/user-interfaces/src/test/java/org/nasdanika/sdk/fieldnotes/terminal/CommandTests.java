package org.nasdanika.sdk.fieldnotes.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library;
import org.nasdanika.sdk.fieldnotes.terminal.library.LibraryCommand;
import org.nasdanika.sdk.fieldnotes.terminal.library.ProgramTerminal;

import picocli.CommandLine;
import picocli.CommandLine.Help.Ansi;

/**
 * A command: words go in, text comes out, and there is a number at the end.
 */
class CommandTests {

	private static final LocalDate JANUARY_4 = LocalDate.of(2027, 1, 4);

	// tag::run[]
	record Answer(int exitCode, String out, String err) {}

	private final Library town = Library.town(JANUARY_4);

	private Answer library(Ansi colors, String... words) {
		StringWriter out = new StringWriter();
		StringWriter err = new StringWriter();
		CommandLine library = LibraryCommand.commandLine(town, ProgramTerminal.none()) // <1>
				.setOut(new PrintWriter(out, true))
				.setErr(new PrintWriter(err, true))
				.setColorScheme(CommandLine.Help.defaultColorScheme(colors));
		return new Answer(library.execute(words), out.toString(), err.toString());
	}
	// end::run[]

	// tag::answers[]
	@Test
	void anAnswerForAPersonAndOneForAProgram() {
		Answer lent = library(Ansi.OFF, "lend", "origin", "ada");
		assertThat(lent.exitCode()).isZero();
		assertThat(lent.out()).contains("for Ada Marsh until 2027-01-25");

		assertThat(library(Ansi.OFF, "lend", "origin", "ben").exitCode()).isEqualTo(1); // <1>

		Answer unknown = library(Ansi.OFF, "lend", "origins", "ben");
		assertThat(unknown.exitCode()).isEqualTo(2); // <2>
		assertThat(unknown.out()).isEmpty();
		assertThat(unknown.err()).contains("There is no book origins"); // <3>
	}
	// end::answers[]

	@Test
	void whatIsOutHasAColorOnlyForWhoeverLooks() {
		library(Ansi.OFF, "lend", "origin", "ada");
		String plain = library(Ansi.OFF, "books").out();
		String colored = library(Ansi.ON, "books").out();
		assertThat(plain).doesNotContain("\u001b").contains("out until 2027-01-25");
		assertThat(colored).contains("\u001b[33mout until 2027-01-25");
		Evidence.write("books.txt", plain);
	}

	// tag::missing[]
	@Test
	void whatIsMissingIsAnErrorWhenThereIsNobodyToAsk() {
		Answer answer = library(Ansi.OFF, "lend", "origin");
		assertThat(answer.exitCode()).isEqualTo(2);
		assertThat(answer.err()).contains("Which book, and who borrows it?");
	}
	// end::missing[]

	@Test
	void helpIsWrittenByNobody() {
		Answer help = library(Ansi.OFF, "screen", "--help");
		assertThat(help.exitCode()).isZero();
		assertThat(help.out()).contains("--mouse", "--tick-rate"); // From TamboUI's options
		Evidence.write("help.txt", library(Ansi.OFF, "lend", "--help").out());
	}

	@Test
	void countingWithoutATerminalIsOnlyTheResult() {
		assertThat(library(Ansi.OFF, "count", "--pause", "0").out().strip()).isEqualTo("5 of 5 on the shelf");
	}

}
