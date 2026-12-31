package org.nasdanika.sdk.fieldnotes.terminal.library;

import java.util.List;
import java.util.concurrent.Callable;

import org.jline.reader.Completer;
import org.jline.reader.EndOfFileException;
import org.jline.reader.LineReader;
import org.jline.reader.LineReaderBuilder;
import org.jline.reader.UserInterruptException;
import org.jline.reader.impl.completer.AggregateCompleter;
import org.jline.reader.impl.completer.ArgumentCompleter;
import org.jline.reader.impl.completer.NullCompleter;
import org.jline.reader.impl.completer.StringsCompleter;
import org.jline.terminal.Terminal;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library.Book;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library.Member;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Help.Ansi;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Spec;

/**
 * A desk with somebody behind it: one command after another, with the library open in between.
 */
@Command(name = "desk", description = "Takes one command after another, until exit")
class DeskCommand implements Callable<Integer> {

	@ParentCommand
	private LibraryCommand parent;

	@Spec
	private CommandSpec spec;

	// tag::desk[]
	@Override
	public Integer call() {
		Terminal terminal = parent.terminal.open().orElseThrow(
				() -> new ParameterException(spec.commandLine(), "There is nobody at the desk"));
		CommandLine commands = commands(terminal);
		LineReader reader = LineReaderBuilder.builder() // <1>
				.terminal(terminal)
				.completer(completer())
				.build();
		while (true) {
			try {
				reader.readLine("desk> ");
				List<String> words = reader.getParsedLine().words(); // <2>
				if (words.getFirst().equals("exit")) {
					return 0;
				}
				if (!words.getFirst().isEmpty()) {
					commands.execute(words.toArray(String[]::new)); // <3>
				}
			} catch (UserInterruptException e) {
				// Ctrl+C: not this line, but the next one // <4>
			} catch (EndOfFileException e) {
				return 0; // Ctrl+D
			}
		}
	}

	private CommandLine commands(Terminal terminal) {
		CommandLine commands = LibraryCommand.commandLine(parent.library, parent.terminal); // <5>
		commands.getCommandSpec().removeSubcommand("desk"); // Not a desk at a desk
		commands.setColorScheme(CommandLine.Help.defaultColorScheme(Ansi.ON));
		return commands.setOut(terminal.writer()).setErr(terminal.writer());
	}
	// end::desk[]

	// tag::completer[]
	private Completer completer() {
		List<String> books = parent.library.books().stream().map(Book::id).toList();
		List<String> members = parent.library.members().stream().map(Member::id).toList();
		return new AggregateCompleter(
				new ArgumentCompleter(
						new StringsCompleter("lend"), new StringsCompleter(books),
						new StringsCompleter(members), NullCompleter.INSTANCE),
				new ArgumentCompleter(
						new StringsCompleter("return"), new StringsCompleter(books),
						NullCompleter.INSTANCE),
				new ArgumentCompleter(
						new StringsCompleter("books", "count", "screen", "exit"),
						NullCompleter.INSTANCE));
	}
	// end::completer[]

}
