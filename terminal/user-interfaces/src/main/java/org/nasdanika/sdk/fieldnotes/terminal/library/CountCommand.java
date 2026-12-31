package org.nasdanika.sdk.fieldnotes.terminal.library;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;

import org.jline.terminal.Terminal;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library.Book;

import dev.tamboui.backend.jline3.JLineBackend;
import dev.tamboui.inline.InlineDisplay;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Color;
import dev.tamboui.style.Style;
import dev.tamboui.widgets.gauge.Gauge;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Spec;

/**
 * Goes along the shelves and counts. It takes a while, so whoever waits sees how far it is.
 */
@Command(name = "count", description = "Goes along the shelves and counts the books")
class CountCommand implements Callable<Integer> {

	/** Who is told how it is going. */
	interface Progress extends AutoCloseable {

		void report(int done, int all, String now);

		void missing(String what);

		@Override
		void close() throws IOException;

	}

	@Option(names = "--pause", defaultValue = "400", description = "Milliseconds for each book")
	private int pause;

	@ParentCommand
	private LibraryCommand parent;

	@Spec
	private CommandSpec spec;

	// tag::count[]
	@Override
	public Integer call() throws Exception {
		List<Book> books = parent.library.books();
		int there = 0;
		try (Progress progress = progress(parent.terminal.open())) {
			for (int i = 0; i < books.size(); i++) {
				Book book = books.get(i);
				progress.report(i, books.size(), book.title());
				Thread.sleep(pause); // Somebody walks to the shelf
				if (parent.library.loan(book).isEmpty()) {
					there++;
				} else {
					progress.missing(book.title() + " is out");
				}
			}
		}
		spec.commandLine().getOut().println(there + " of " + books.size() + " on the shelf"); // <1>
		return 0;
	}

	private static Progress progress(Optional<Terminal> terminal) throws IOException {
		return terminal.isPresent() ? new Bar(terminal.get()) : new Silence(); // <2>
	}
	// end::count[]

	// tag::bar[]
	private static class Bar implements Progress {

		private static final int ROWS = 2;

		private final Terminal terminal;
		private final InlineDisplay display;

		Bar(Terminal terminal) throws IOException {
			this.terminal = terminal;
			display = InlineDisplay.withBackend(ROWS, new JLineBackend(terminal)); // <1>
		}

		@Override
		public void report(int done, int all, String now) {
			display.render((area, buffer) -> { // <2>
				buffer.setString(0, 0, now, Style.EMPTY);
				Gauge.builder()
						.ratio((double) done / all)
						.label(done + " of " + all)
						.gaugeColor(Color.GREEN)
						.build()
						.render(new Rect(0, 1, Math.min(40, area.width()), 1), buffer);
			});
		}

		@Override
		public void missing(String what) {
			display.println(what); // <3>
		}

		@Override
		public void close() throws IOException {
			display.close();
			ProgramTerminal.giveBack(terminal, ROWS); // <4>
		}

	}
	// end::bar[]

	/** Nobody is looking, so there is nothing but the result. */
	private static class Silence implements Progress {

		@Override
		public void report(int done, int all, String now) {}

		@Override
		public void missing(String what) {}

		@Override
		public void close() {}

	}

}
