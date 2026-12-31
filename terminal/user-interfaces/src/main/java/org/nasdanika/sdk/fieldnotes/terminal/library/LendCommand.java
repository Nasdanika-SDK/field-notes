package org.nasdanika.sdk.fieldnotes.terminal.library;

import java.util.Optional;
import java.util.concurrent.Callable;

import org.jline.terminal.Terminal;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library.Loan;

import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Spec;

/**
 * Lends a book. It takes what it needs from the command line, and asks for it when it is not there and
 * there is somebody to ask.
 */
// tag::lend[]
@Command(name = "lend", description = "Lends a book, and asks what is missing")
class LendCommand implements Callable<Integer> {

	@Parameters(index = "0", arity = "0..1", paramLabel = "<book>",
			description = "The book, such as origin")
	private String book;

	@Parameters(index = "1", arity = "0..1", paramLabel = "<member>",
			description = "Who borrows it, such as ada")
	private String member;

	@Option(names = "--weeks", defaultValue = "3",
			description = "For how long, ${DEFAULT-VALUE} by default")
	private int weeks;

	// end::lend[]
	@ParentCommand
	private LibraryCommand parent;

	@Spec
	private CommandSpec spec;

	// tag::call[]
	@Override
	public Integer call() throws Exception {
		Optional<LendForm.Request> request = book == null || member == null
				? ask()
				: Optional.of(new LendForm.Request(
						parent.book(spec, book), parent.member(spec, member), weeks));
		if (request.isEmpty()) {
			return 1; // <1>
		}
		Optional<Loan> loan = request.get().lend(parent.library);
		spec.commandLine().getOut().println(loan
				.map(l -> l.book().title() + ", for " + l.member().name() + " until " + l.due())
				.orElse("There is none on the shelf"));
		return loan.isPresent() ? 0 : 1; // <2>
	}

	private Optional<LendForm.Request> ask() throws Exception {
		Terminal terminal = parent.terminal.open().orElseThrow(() -> new ParameterException( // <3>
				spec.commandLine(), "Which book, and who borrows it?"));
		LendForm form = new LendForm(parent.library, book, weeks);
		return form.ask(terminal);
	}
	// end::call[]

}
