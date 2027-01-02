package org.nasdanika.sdk.fieldnotes.terminal;

import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.buffer.Cell;
import dev.tamboui.layout.Rect;
import dev.tamboui.style.Color;
import dev.tamboui.style.Style;

/**
 * What a terminal shows after it has received some characters. The terminal is the emulator that comes
 * with JLine, so what is on the screen is not this note's opinion.
 */
record Screen(int columns, int rows, long[] cells) {

	/** The emulator of JLine 3 takes these for "restore the cursor". A terminal ignores what it does not know. */
	private static final String KEYBOARD_PROTOCOL = "\u001b\\[[<>=?][0-9;]*u";

	/** It takes the parts of an exact color for something else, and knows 256 colors. */
	private static final Pattern EXACT_COLOR = Pattern.compile("([34]8);2;(\\d+);(\\d+);(\\d+)");

	/** And it has no pictures. */
	private static final String PICTURES = "\u001b[P_][^\u001b]*\u001b\\\\";

	static Screen after(String sent, int columns, int rows) {
		try {
			String known = EXACT_COLOR
					.matcher(sent.replaceAll(KEYBOARD_PROTOCOL, "").replaceAll(PICTURES, ""))
					.replaceAll(color -> color.group(1) + ";5;" + (16 + 36 * sixth(color, 2) + 6 * sixth(color, 3) + sixth(color, 4)));
			Object emulator = EMULATOR.getConstructor(int.class, int.class).newInstance(columns, rows);
			EMULATOR.getMethod("write", CharSequence.class).invoke(emulator, known);
			long[] cells = new long[columns * rows];
			EMULATOR.getMethod("dump", long[].class, int.class, int.class, int.class, int.class, int[].class)
					.invoke(emulator, cells, 0, 0, rows, columns, null);
			return new Screen(columns, rows, cells);
		} catch (InvocationTargetException e) {
			throw new IllegalStateException(e.getCause());
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static int sixth(MatchResult color, int part) {
		return Math.round(Integer.parseInt(color.group(part)) / 51f);
	}

	private static final Class<?> EMULATOR = emulator();

	/** JLine 4 has the emulator in another package than JLine 3. */
	private static Class<?> emulator() {
		for (String name: List.of("org.jline.utils.ScreenTerminal", "org.jline.builtins.ScreenTerminal")) {
			try {
				return Class.forName(name);
			} catch (ClassNotFoundException e) {
				// The other one
			}
		}
		throw new IllegalStateException("JLine has no emulator");
	}

	/** The lines, without spaces at the end and without empty lines below the last one. */
	String text() {
		StringBuilder ret = new StringBuilder();
		for (int y = 0; y < rows; y++) {
			StringBuilder line = new StringBuilder();
			for (int x = 0; x < columns; x++) {
				line.append(symbol(x, y));
			}
			ret.append(line.toString().stripTrailing()).append('\n');
		}
		return ret.toString().stripTrailing();
	}

	List<String> lines() {
		return text().lines().toList();
	}

	private long cell(int x, int y) {
		return cells[y * columns + x];
	}

	private String symbol(int x, int y) {
		int character = (int) (cell(x, y) & 0xFFFFFFFFL);
		return character < ' ' ? " " : Character.toString(character);
	}

	/** The same as a buffer of TamboUI, which can be drawn as a picture. */
	Buffer buffer() {
		Buffer ret = Buffer.empty(Rect.of(columns, rows));
		for (int y = 0; y < rows; y++) {
			for (int x = 0; x < columns; x++) {
				ret.set(x, y, new Cell(symbol(x, y), style((int) (cell(x, y) >>> 32))));
			}
		}
		return ret;
	}

	/** Four bits of flags for the colors, four for the text, and four bits for each part of a color. */
	private static Style style(int attributes) {
		Style ret = Style.EMPTY;
		if ((attributes & 0x10000000) != 0) {
			ret = ret.fg(color(attributes >> 12));
		}
		if ((attributes & 0x20000000) != 0) {
			ret = ret.bg(color(attributes));
		}
		if ((attributes & 0x01000000) != 0) {
			ret = ret.underlined();
		}
		if ((attributes & 0x02000000) != 0) {
			ret = ret.reversed();
		}
		if ((attributes & 0x08000000) != 0) {
			ret = ret.bold();
		}
		return ret;
	}

	private static Color color(int bits) {
		int red = bits >> 8 & 0xF;
		int green = bits >> 4 & 0xF;
		int blue = bits & 0xF;
		if (Math.max(red, Math.max(green, blue)) == 8 && !(red == green && green == blue)) {
			return Color.rgb(bright(red), bright(green), bright(blue));
		}
		return Color.rgb(red * 17, green * 17, blue * 17);
	}

	/** The emulator has the dark colors of an old monitor. A terminal of today shows them brighter. */
	private static int bright(int bits) {
		return bits == 0 ? 0x50 : 0xE0;
	}

}
