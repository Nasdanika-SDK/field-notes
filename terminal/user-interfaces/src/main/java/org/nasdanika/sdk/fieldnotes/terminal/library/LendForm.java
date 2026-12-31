package org.nasdanika.sdk.fieldnotes.terminal.library;

import static dev.tamboui.toolkit.Toolkit.column;
import static dev.tamboui.toolkit.Toolkit.form;
import static dev.tamboui.toolkit.Toolkit.text;

import java.util.List;
import java.util.Optional;

import org.jline.terminal.Terminal;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library.Book;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library.Loan;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library.Member;

import dev.tamboui.backend.jline3.JLineBackend;
import dev.tamboui.toolkit.app.InlineToolkitRunner;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.elements.FormElement;
import dev.tamboui.tui.InlineTuiConfig;
import dev.tamboui.tui.bindings.KeyTrigger;
import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.widgets.form.FieldType;
import dev.tamboui.widgets.form.FormState;
import dev.tamboui.widgets.form.ValidationResult;
import dev.tamboui.widgets.form.Validators;

/**
 * A form for a loan: a few fields that are filled in together, in any order, and checked before anything
 * happens. The command asks with it under the prompt, and the screen shows it in a dialog.
 */
class LendForm {

	/** What the form is for: everything that a loan needs. */
	record Request(Book book, Member member, int weeks) {

		Optional<Loan> lend(Library library) {
			return library.lend(book, member, weeks);
		}

	}

	private static final int HEIGHT = 7;

	private final Library library;
	private final List<Book> shelf;
	private final FormState state;
	private Request request;

	// tag::state[]
	LendForm(Library library, String book, int weeks) {
		this.library = library;
		this.shelf = library.books().stream()
				.filter(b -> library.loan(b).isEmpty()) // <1>
				.toList();
		this.state = FormState.builder()
				.selectField("book", shelf.stream().map(Book::title).toList(), indexOf(book))
				.textField("member")
				.textField("weeks", String.valueOf(weeks))
				.build();
	}
	// end::state[]

	private int indexOf(String id) {
		for (int i = 0; i < shelf.size(); i++) {
			if (shelf.get(i).id().equals(id)) {
				return i;
			}
		}
		return 0;
	}

	// tag::form[]
	FormElement element(Runnable done) {
		return form(state) // <1>
				.labelWidth(8)
				.field("book", "Book", FieldType.SELECT)
				.field("member", "Member",
						Validators.required("Who borrows it?"),
						id -> library.member(id).isPresent() // <2>
								? ValidationResult.valid()
								: ValidationResult.invalid("There is no member " + id))
				.field("weeks", "Weeks",
						Validators.required("For how long?"), // <3>
						Validators.range(1, 8, "From 1 to 8"))
				.showInlineErrors(true)
				.fieldSpacing(0)
				.submitOnEnter(true)
				.onSubmit(form -> { // <4>
					request = new Request(
							shelf.get(form.selectIndex("book")),
							library.member(form.textValue("member")).orElseThrow(),
							Integer.parseInt(form.textValue("weeks")));
					done.run();
				});
	}
	// end::form[]

	/** What was submitted, or nothing if it was not. */
	Optional<Request> request() {
		return Optional.ofNullable(request);
	}

	// tag::ask[]
	Optional<Request> ask(Terminal terminal) throws Exception {
		InlineTuiConfig config = InlineTuiConfig.builder(HEIGHT) // <1>
				.noTick() // <2>
				.build();
		try (var runner = InlineToolkitRunner.create(new JLineBackend(terminal), config)) {
			runner.run(() -> view(runner::quit)); // <3>
		}
		ProgramTerminal.giveBack(terminal, HEIGHT); // <4>
		return request();
	}

	private Element view(Runnable quit) {
		return column(
				element(quit),
				text("Tab next field   Enter lend   Esc leave").dim().length(1))
				.on(KeyTrigger.key(KeyCode.ESCAPE), event -> quit.run());
	}
	// end::ask[]

}
