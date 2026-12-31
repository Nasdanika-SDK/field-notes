package org.nasdanika.sdk.fieldnotes.terminal;

import java.util.List;

import org.jline.keymap.BindingReader;
import org.jline.keymap.KeyMap;
import org.jline.terminal.Attributes;
import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStyle;
import org.jline.utils.InfoCmp.Capability;

/**
 * A list to choose from, on a screen of its own, with nothing but a terminal: this is what a library for
 * user interfaces does for its users.
 */
final class Chooser {

	private Chooser() {}

	// tag::keys[]
	private enum Key { UP, DOWN, ENTER }

	private static KeyMap<Key> keys(Terminal terminal) {
		KeyMap<Key> keys = new KeyMap<>();
		keys.bind(Key.UP, KeyMap.key(terminal, Capability.key_up), KeyMap.esc() + "[A"); // <1>
		keys.bind(Key.DOWN, KeyMap.key(terminal, Capability.key_down), KeyMap.esc() + "[B");
		keys.bind(Key.ENTER, "\r");
		return keys;
	}
	// end::keys[]

	// tag::choose[]
	static int choose(Terminal terminal, List<String> items) {
		Attributes before = terminal.enterRawMode(); // <1>
		terminal.puts(Capability.enter_ca_mode); // <2>
		terminal.puts(Capability.cursor_invisible);
		try {
			BindingReader reader = new BindingReader(terminal.reader());
			KeyMap<Key> keys = keys(terminal);
			int selected = 0;
			while (true) {
				draw(terminal, items, selected);
				switch (reader.readBinding(keys)) { // <3>
					case UP -> selected = Math.max(0, selected - 1);
					case DOWN -> selected = Math.min(items.size() - 1, selected + 1);
					case ENTER -> {
						return selected;
					}
					case null -> { // <4>
						return -1;
					}
				}
			}
		} finally { // <5>
			terminal.puts(Capability.cursor_visible);
			terminal.puts(Capability.exit_ca_mode);
			terminal.setAttributes(before);
			terminal.flush();
		}
	}
	// end::choose[]

	// tag::draw[]
	private static void draw(Terminal terminal, List<String> items, int selected) {
		int width = items.stream().mapToInt(String::length).max().orElse(0);
		int left = (terminal.getWidth() - width) / 2; // <1>
		int top = (terminal.getHeight() - items.size()) / 2;
		terminal.puts(Capability.clear_screen);
		for (int i = 0; i < items.size(); i++) {
			var style = i == selected ? AttributedStyle.INVERSE : AttributedStyle.DEFAULT;
			terminal.puts(Capability.cursor_address, top + i, left); // <2>
			new AttributedString(items.get(i), style).print(terminal); // <3>
		}
		terminal.flush();
	}
	// end::draw[]

}
