package org.nasdanika.sdk.fieldnotes.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library;
import org.nasdanika.sdk.fieldnotes.terminal.library.Library.Book;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.buffer.DiffResult;
import dev.tamboui.layout.Constraint;
import dev.tamboui.layout.Layout;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Color;
import dev.tamboui.style.Style;
import dev.tamboui.widgets.barchart.BarChart;
import dev.tamboui.widgets.barchart.BarGroup;
import dev.tamboui.widgets.block.Block;
import dev.tamboui.widgets.block.Borders;
import dev.tamboui.widgets.gauge.Gauge;
import dev.tamboui.widgets.sparkline.Sparkline;
import dev.tamboui.widgets.table.Row;
import dev.tamboui.widgets.table.Table;
import dev.tamboui.widgets.table.TableState;
import dev.tamboui.widgets.tabs.Tabs;
import dev.tamboui.widgets.tabs.TabsState;

/**
 * What a screen of TamboUI is made of. None of it needs a terminal.
 */
class WidgetTests {

	private final Library town = Library.town(LocalDate.of(2027, 1, 4));

	/** The characters of a buffer. */
	private static List<String> lines(Buffer buffer) {
		return IntStream.range(0, buffer.height())
				.mapToObj(y -> {
					StringBuilder line = new StringBuilder();
					for (int x = 0; x < buffer.width(); x++) {
						line.append(buffer.get(x, y).symbol());
					}
					return line.toString().stripTrailing();
				})
				.toList();
	}

	// tag::buffer[]
	@Test
	void aBufferIsAScreenInMemory() {
		Buffer buffer = Buffer.empty(Rect.of(24, 3)); // <1>
		buffer.setString(2, 1, "Walden", Style.EMPTY.fg(Color.YELLOW).bold()); // <2>
		buffer.setString(16, 2, "too long for this", Style.EMPTY); // <3>
		assertThat(lines(buffer)).containsExactly("", "  Walden", "                too long");
		assertThat(buffer.get(2, 1).style().fg()).contains(Color.YELLOW); // <4>
	}
	// end::buffer[]

	// tag::diff[]
	@Test
	void onlyTheDifferenceIsSent() {
		Buffer before = Buffer.empty(Rect.of(80, 24)); // <1>
		before.setString(0, 0, "4 of 5 on the shelf", Style.EMPTY);
		Buffer now = Buffer.empty(Rect.of(80, 24)); // <2>
		now.setString(0, 0, "5 of 5 on the shelf", Style.EMPTY);

		DiffResult difference = new DiffResult();
		before.diff(now, difference);
		assertThat(difference.size()).isEqualTo(1); // <3>
		assertThat(difference.getCell(0).symbol()).isEqualTo("5");
	}
	// end::diff[]

	// tag::layout[]
	private static List<Rect> shelfAndCard(Rect area) {
		Layout layout = area.width() < 60 ? Layout.vertical() : Layout.horizontal(); // <1>
		return layout
				.constraints(Constraint.percentage(60), Constraint.fill()) // <2>
				.split(area);
	}

	@Test
	void aScreenOfAnotherSize() {
		assertThat(shelfAndCard(Rect.of(100, 30))) // <3>
				.containsExactly(new Rect(0, 0, 60, 30), new Rect(60, 0, 40, 30));
		assertThat(shelfAndCard(Rect.of(40, 30)))
				.containsExactly(new Rect(0, 0, 40, 18), new Rect(0, 18, 40, 12));
	}
	// end::layout[]

	// tag::table[]
	private Table table(List<Book> books) {
		return Table.builder()
				.header(Row.from("Title", "Year").style(Style.EMPTY.bold()))
				.rows(books.stream()
						.map(book -> Row.from(book.title(), String.valueOf(book.year())))
						.toList())
				.widths(Constraint.fill(), Constraint.length(4))
				.highlightStyle(Style.EMPTY.reversed())
				.highlightSymbol("> ")
				.build();
	}

	@Test
	void aWidgetForgetsAndItsStateRemembers() {
		TableState state = new TableState(); // <1>
		state.select(4);
		Buffer buffer = Buffer.empty(Rect.of(40, 4)); // <2>
		table(town.books()).render(buffer.area(), buffer, state); // <3>
		assertThat(lines(buffer)).containsExactly(
				"  Title                             Year",
				"  On the Origin of Species          1859",
				"  Walden                            1854",
				"> The War of the Worlds             1898"); // <4>
		assertThat(state.offset()).isEqualTo(2); // <5>
	}
	// end::table[]

	/** A few of the widgets, for a picture. */
	@Test
	void aFewOfThem() {
		Buffer buffer = Buffer.empty(Rect.of(76, 17));
		List<Rect> rows = Layout.vertical()
				.constraints(Constraint.length(1), Constraint.length(8), Constraint.length(8))
				.split(buffer.area());

		TabsState tabs = new TabsState();
		tabs.select(1);
		Tabs.builder().titles("Books", "Loans", "Members").highlightStyle(Style.EMPTY.reversed()).build()
				.render(rows.get(0), buffer, tabs);

		TableState state = new TableState();
		state.select(2);
		Block shelf = box("Table");
		shelf.render(rows.get(1), buffer);
		table(town.books()).render(shelf.inner(rows.get(1)), buffer, state);

		List<Rect> columns = Layout.horizontal()
				.constraints(Constraint.fill(), Constraint.fill(), Constraint.fill())
				.split(rows.get(2));
		BarChart.builder().data(BarGroup.of(3, 5, 2, 4)).barWidth(3).barGap(2).barColor(Color.CYAN).block(box("BarChart")).build()
				.render(columns.get(0), buffer);
		Sparkline.builder().data(1, 3, 2, 5, 4, 7, 6, 8, 3, 2, 4, 6, 7, 5, 3, 1, 2, 4, 6, 8)
				.style(Style.EMPTY.fg(Color.GREEN)).block(box("Sparkline")).build()
				.render(columns.get(1), buffer);
		Gauge.builder().percent(60).label("3 of 5").gaugeColor(Color.YELLOW).block(box("Gauge")).build()
				.render(columns.get(2), buffer);
		assertThat(String.join("\n", lines(buffer))).contains("Moby-Dick", "3 of 5");
		Evidence.picture("widgets", "widgets", buffer);
	}

	private static Block box(String title) {
		return Block.builder().title(title).borders(Borders.ALL).build();
	}

}
