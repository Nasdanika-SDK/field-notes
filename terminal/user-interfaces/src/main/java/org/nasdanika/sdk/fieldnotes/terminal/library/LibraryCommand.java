package org.nasdanika.sdk.fieldnotes.terminal.library;

import java.time.LocalDate;

import org.nasdanika.sdk.fieldnotes.terminal.library.Library.Book;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library.Member;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.ScopeType;
import picocli.CommandLine.Help.Ansi;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Spec;

/**
 * The program: one library, and a command for each way to talk to it.
 */
// tag::root[]
@Command(
		name = "library",
		description = "The library of a small town",
		version = "library 1",
		mixinStandardHelpOptions = true,
		scope = ScopeType.INHERIT, // --help for every command
		subcommands = {
			BooksCommand.class,
			LendCommand.class,
			ReturnCommand.class,
			CountCommand.class,
			DeskCommand.class,
			ScreenCommand.class
		})
public class LibraryCommand implements Runnable {

	final Library library; // <1>
	final ProgramTerminal terminal; // <2>
	// end::root[]

	@Spec
	private CommandSpec spec;

	LibraryCommand(Library library, ProgramTerminal terminal) {
		this.library = library;
		this.terminal = terminal;
	}

	@Override
	public void run() {
		throw new ParameterException(spec.commandLine(), "What should the library do?");
	}

	Book book(CommandSpec command, String id) {
		return library.book(id).orElseThrow(
				() -> new ParameterException(command.commandLine(), "There is no book " + id));
	}

	Member member(CommandSpec command, String id) {
		return library.member(id).orElseThrow(
				() -> new ParameterException(command.commandLine(), "There is no member " + id));
	}

	// tag::main[]
	public static CommandLine commandLine(Library library, ProgramTerminal terminal) {
		return new CommandLine(new LibraryCommand(library, terminal));
	}

	public static void main(String[] args) throws Exception {
		int exitCode;
		try (ProgramTerminal terminal = new ProgramTerminal()) {
			CommandLine library = commandLine(Library.town(LocalDate.now()), terminal);
			library.setColorScheme(CommandLine.Help.defaultColorScheme(colors()));
			exitCode = library.execute(args);
		}
		System.exit(exitCode); // <1>
	}
	// end::main[]

	// tag::colors[]
	/** Colors are for a person who looks, and who has not asked for none. */
	private static Ansi colors() {
		boolean looks = System.console() != null && System.console().isTerminal(); // <1>
		String noColor = System.getenv("NO_COLOR"); // <2>
		return looks && (noColor == null || noColor.isEmpty()) ? Ansi.ON : Ansi.OFF;
	}
	// end::colors[]

}
