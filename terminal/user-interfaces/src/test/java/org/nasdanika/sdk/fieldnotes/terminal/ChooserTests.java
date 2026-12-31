package org.nasdanika.sdk.fieldnotes.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.jline.terminal.Attributes;
import org.junit.jupiter.api.Test;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library.Book;

import dev.tamboui.backend.jline3.JLineBackend;

/**
 * The same list twice: with a terminal and nothing else, and with a widget.
 */
class ChooserTests {

	private static final List<String> TITLES = Library.town(LocalDate.of(2027, 1, 4)).books().stream()
			.map(Book::title)
			.toList();

	private static final String ERASE = "\u001b[2J";

	/** How much a program sends for its first screen, and for one step down. */
	private record Sent(int first, String step) {}

	private static Sent choose(VirtualTerminal person, String name, Callable<Integer> chooser) throws Exception {
		person.terminal().writer().print("$ library choose\n");
		person.terminal().flush();
		Attributes before = new Attributes(person.terminal().getAttributes());
		int start = person.sent().length();

		CompletableFuture<Integer> choice = VirtualTerminal.start(chooser);
		person.await("The War of the Worlds");
		int first = person.sent().length();
		person.type(VirtualTerminal.DOWN);
		person.await(() -> person.sent().length() > first, "a step down");
		Thread.sleep(200); // All of it
		String step = person.sent().substring(first);
		Evidence.picture(name, "library", person.screen());
		person.type(VirtualTerminal.ENTER);

		assertThat(choice.get(5, TimeUnit.SECONDS)).isEqualTo(1);
		assertThat(person.screen().text()).isEqualTo("$ library choose");
		assertThat(person.terminal().getAttributes().toString()).isEqualTo(before.toString());
		return new Sent(first - start, step);
	}

	// tag::cost[]
	@Test
	void aScreenAsAWholeAndTheDifference() throws Exception {
		try (VirtualTerminal one = new VirtualTerminal(60, 12);
				VirtualTerminal other = new VirtualTerminal(60, 12)) {
			Sent all = choose(one, "chooser", () -> Chooser.choose(one.terminal(), TITLES));
			Sent difference = choose(other, "widget-chooser",
					() -> WidgetChooser.choose(new JLineBackend(other.terminal()), TITLES));
			assertThat(all.step()).contains(ERASE, TITLES.getLast()); // <1>
			assertThat(difference.step()).doesNotContain(ERASE, TITLES.getLast()); // <2>
			// end::cost[]
			Evidence.write("sent.txt", String.format("""
					                     first screen   one step down
					With a terminal      %8d       %8d
					With a widget        %8d       %8d
					""", all.first(), all.step().length(), difference.first(), difference.step().length()));
			// tag::cost[]
		}
	}
	// end::cost[]

}
