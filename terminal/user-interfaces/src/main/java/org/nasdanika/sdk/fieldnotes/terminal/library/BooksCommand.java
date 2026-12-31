package org.nasdanika.sdk.fieldnotes.terminal.library;

import java.io.PrintWriter;

import org.nasdanika.sdk.fieldnotes.terminal.library.Library.Book;

import picocli.CommandLine.Command;
import picocli.CommandLine.Help.Ansi;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Spec;

// tag::books[]
@Command(name = "books", description = "What there is, and what is out")
class BooksCommand implements Runnable {

	@ParentCommand
	private LibraryCommand parent;

	@Spec
	private CommandSpec spec;

	@Override
	public void run() {
		PrintWriter out = spec.commandLine().getOut(); // <1>
		Ansi ansi = spec.commandLine().getColorScheme().ansi(); // <2>
		for (Book book: parent.library.books()) {
			String line = String.format("%-8s%-34s", book.id(), book.title());
			String loan = parent.library.loan(book)
					.map(l -> "out until " + l.due())
					.orElse("");
			out.println((line + ansi.string("@|yellow " + loan + "|@")).stripTrailing()); // <3>
		}
	}

}
// end::books[]
