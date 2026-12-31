package org.nasdanika.sdk.fieldnotes.terminal.library;

import java.util.concurrent.Callable;

import org.nasdanika.sdk.fieldnotes.terminal.library.Library.Book;

import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Spec;

@Command(name = "return", description = "Takes a book back")
class ReturnCommand implements Callable<Integer> {

	@ParentCommand
	private LibraryCommand parent;

	@Spec
	private CommandSpec spec;

	@Parameters(paramLabel = "<book>", description = "The book, such as origin")
	private String id;

	@Override
	public Integer call() {
		Book book = parent.book(spec, id);
		boolean back = parent.library.takeBack(book);
		spec.commandLine().getOut().println(book.title() + (back ? " is back" : " was not out"));
		return back ? 0 : 1;
	}

}
