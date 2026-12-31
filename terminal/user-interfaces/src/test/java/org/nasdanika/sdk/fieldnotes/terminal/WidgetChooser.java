package org.nasdanika.sdk.fieldnotes.terminal;

import java.util.List;

import dev.tamboui.layout.Rect;
import dev.tamboui.style.Style;
import dev.tamboui.terminal.Backend;
import dev.tamboui.tui.TuiConfig;
import dev.tamboui.tui.TuiRunner;
import dev.tamboui.tui.event.KeyEvent;
import dev.tamboui.widgets.list.ListState;
import dev.tamboui.widgets.list.ListWidget;

/**
 * The same list to choose from, with a widget of TamboUI in its loop.
 */
final class WidgetChooser {

	private WidgetChooser() {}

	// tag::choose[]
	static int choose(Backend backend, List<String> items) throws Exception {
		ListWidget list = ListWidget.builder() // <1>
				.items(items.toArray(String[]::new))
				.highlightStyle(Style.EMPTY.reversed())
				.highlightSymbol("")
				.build();
		ListState state = new ListState(); // <2>
		state.select(0);
		TuiConfig config = TuiConfig.builder().backend(backend).noTick().build();
		try (TuiRunner runner = TuiRunner.create(config)) { // <3>
			runner.run(
					(event, r) -> { // <4>
						if (!(event instanceof KeyEvent key)) {
							return false;
						}
						if (key.isUp()) {
							state.selectPrevious();
						} else if (key.isDown()) {
							state.selectNext(items.size());
						} else if (key.isConfirm()) {
							r.quit();
						}
						return true;
					},
					frame -> frame.renderStatefulWidget( // <5>
							list, middle(frame.area(), items), state));
		}
		return state.selected();
	}

	private static Rect middle(Rect area, List<String> items) {
		int width = items.stream().mapToInt(String::length).max().orElse(0);
		int left = (area.width() - width) / 2;
		int top = (area.height() - items.size()) / 2;
		return new Rect(left, top, width, items.size());
	}
	// end::choose[]

}
