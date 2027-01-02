package org.nasdanika.sdk.fieldnotes.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.jline.terminal.Terminal;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.nasdanika.sdk.fieldnotes.support.TestedWith;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library;
import org.nasdanika.sdk.fieldnotes.terminal.library.LibraryCommand;
import org.nasdanika.sdk.fieldnotes.terminal.library.ProgramTerminal;

import dev.tamboui.backend.jline3.JLineBackend;
import dev.tamboui.buffer.Buffer;
import dev.tamboui.css.engine.StyleEngine;
import dev.tamboui.image.Image;
import dev.tamboui.markdown.MarkdownView;
import dev.tamboui.picocli.TuiMixin;
import dev.tamboui.toolkit.Toolkit;
import dev.tamboui.tui.TuiRunner;
import dev.tamboui.widgets.form.FormState;
import picocli.CommandLine;

/**
 * The screen of the library as a terminal gets it, from the command line to the bytes.
 */
class ScreenTests {

	private final Library town = Library.town(LocalDate.of(2027, 1, 4));

	private CompletableFuture<Integer> screen(VirtualTerminal person) {
		person.terminal().writer().print("$ library screen\n");
		person.terminal().flush();
		return VirtualTerminal.start(() -> LibraryCommand
				.commandLine(town, ProgramTerminal.of(person.terminal()))
				.execute("screen"));
	}

	// tag::screen[]
	@Test
	void fromTheCommandLineToTheTerminal() throws Exception {
		town.lend(town.book("origin").orElseThrow(), town.member("chloe").orElseThrow(), 3);
		try (VirtualTerminal person = new VirtualTerminal(80, 14)) {
			CompletableFuture<Integer> exitCode = screen(person); // <1>
			person.await("Lewis Carroll");
			// end::screen[]
			int first = person.sent().length();
			// tag::screen[]
			person.type(VirtualTerminal.DOWN); // <2>
			person.await("Herman Melville");
			// end::screen[]
			Thread.sleep(200); // All of it
			int step = person.sent().length() - first;
			Evidence.write("sent-screen.txt", String.format("The library          %8d       %8d", first, step));
			assertThat(step).isLessThan(first);
			person.type(VirtualTerminal.DOWN);
			person.await("Chloe Park has it until 2027-01-25");
			assertThat(person.sent()).containsPattern("\u001b\\[[0-9;]*33[;m]"); // Yellow, from library.tcss
			Evidence.picture("screen", "library screen", person.screen());
			person.type("\u001b[A");
			person.await("Herman Melville");
			// tag::screen[]
			person.type("l"); // <3>
			person.await("Weeks");
			// end::screen[]
			person.type("\tb");
			person.await("There is no member b");
			Evidence.picture("dialog", "library screen", person.screen());
			person.type("\u007f");
			person.await(() -> !person.screen().text().contains("There is no member b"), "an empty field");
			// tag::screen[]
			person.type("ada");
			// end::screen[]
			person.await("ada");
			// tag::screen[]
			person.type("\r");
			person.await("Ada Marsh has it until 2027-01-25");
			person.type("q"); // <4>
			assertThat(exitCode.get(5, TimeUnit.SECONDS)).isZero();
			assertThat(person.screen().text()).isEqualTo("$ library screen"); // <5>
		}
	}
	// end::screen[]

	/** The screen expects at least one book. */
	@Test
	void aScreenThatFailsIsNotASuccess() throws Exception {
		Library empty = new Library(LocalDate.of(2027, 1, 4), List.of(), List.of());
		try (VirtualTerminal person = new VirtualTerminal(80, 14)) {
			StringWriter err = new StringWriter();
			CompletableFuture<Integer> exitCode = VirtualTerminal.start(() -> LibraryCommand
					.commandLine(empty, ProgramTerminal.of(person.terminal()))
					.setErr(new PrintWriter(err, true))
					.execute("screen"));
			assertThat(exitCode.get(5, TimeUnit.SECONDS)).isEqualTo(1);
			assertThat(err.toString()).contains("The screen has failed", "IndexOutOfBoundsException");
			assertThat(person.screen().text()).isEmpty();
		}
	}

	@Test
	void withoutATerminalThereIsNoScreen() {
		CommandLine library = LibraryCommand.commandLine(town, ProgramTerminal.none());
		StringWriter err = new StringWriter();
		library.setErr(new PrintWriter(err, true));
		assertThat(library.execute("screen")).isEqualTo(2);
		assertThat(err.toString()).contains("There is no terminal to draw a screen in");
	}

	@AfterAll
	static void testedWith() throws IOException {
		TestedWith.write(
				"JLine has the version of the BOM of the Nasdanika SDK Runtime {runtime}. The versions of PicoCLI and TamboUI are the note's own.",
				CommandLine.class,
				Terminal.class,
				Buffer.class,
				FormState.class,
				TuiRunner.class,
				Toolkit.class,
				StyleEngine.class,
				JLineBackend.class,
				TuiMixin.class,
				Image.class,
				MarkdownView.class);
	}

}
