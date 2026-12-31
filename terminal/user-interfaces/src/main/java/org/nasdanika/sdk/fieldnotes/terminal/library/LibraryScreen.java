package org.nasdanika.sdk.fieldnotes.terminal.library;

import static dev.tamboui.toolkit.Toolkit.column;
import static dev.tamboui.toolkit.Toolkit.dialog;
import static dev.tamboui.toolkit.Toolkit.list;
import static dev.tamboui.toolkit.Toolkit.panel;
import static dev.tamboui.toolkit.Toolkit.row;
import static dev.tamboui.toolkit.Toolkit.stack;
import static dev.tamboui.toolkit.Toolkit.text;

import org.nasdanika.sdk.fieldnotes.terminal.library.Library.Book;

import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.elements.ListElement;
import dev.tamboui.toolkit.elements.Panel;
import dev.tamboui.toolkit.elements.TextElement;
import dev.tamboui.tui.bindings.KeyTrigger;
import dev.tamboui.tui.event.KeyCode;

/**
 * The library on a screen: the books, what is known about the one that is selected, and a dialog to lend
 * it. It does not know what terminal it is on, or whether there is one.
 */
class LibraryScreen {

	private final Library library;

	// tag::state[]
	private final ListElement<Book> books = list() // <1>
			.data(null, this::line)
			.id("books")
			.title("Books")
			.highlightSymbol("> ")
			.on(KeyTrigger.ch('l'), event -> lend())
			.on(KeyTrigger.ch('r'), event -> library().takeBack(selected()));
	private LendForm form; // <2>
	// end::state[]

	LibraryScreen(Library library) {
		this.library = library;
	}

	private Library library() {
		return library;
	}

	Book selected() {
		return library.books().get(books.selected());
	}

	boolean isLending() {
		return form != null;
	}

	// tag::render[]
	Element render() {
		Element page = column(
				row(
						books.data(library.books(), this::line) // <1>
								.focusable(form == null)
								.percent(55),
						card(selected()).fill())
						.fill(),
				text(" l lend   r return   q quit").addClass("keys").length(1));
		return form == null ? page : stack(page, ask()); // <2>
	}

	private TextElement line(Book book) {
		boolean out = library.loan(book).isPresent();
		return text(book.title() + (out ? " (out)" : "")).toggleClass("out", out); // <3>
	}

	private Panel card(Book book) {
		return panel(book.title(),
				text(book.author() + ", " + book.year()),
				text(library.loan(book)
						.map(loan -> loan.member().name() + " has it until " + loan.due())
						.orElse("On the shelf")));
	}
	// end::render[]

	// tag::dialog[]
	private void lend() {
		if (library.loan(selected()).isEmpty()) {
			form = new LendForm(library, selected().id(), 3);
		}
	}

	private Element ask() {
		return dialog("Lend",
				form.element(() -> { // <1>
					form.request().orElseThrow().lend(library);
					form = null;
				}))
				.width(52)
				.on(KeyTrigger.key(KeyCode.ESCAPE), event -> form = null);
	}
	// end::dialog[]

}
