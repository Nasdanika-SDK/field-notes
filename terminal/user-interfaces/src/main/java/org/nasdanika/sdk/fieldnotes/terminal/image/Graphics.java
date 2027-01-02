package org.nasdanika.sdk.fieldnotes.terminal.image;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.jline.terminal.Attributes;
import org.jline.terminal.Terminal;

import dev.tamboui.image.capability.TerminalImageProtocol;

/**
 * How a terminal can show pictures, the best way first, and how large one of its cells is in pixels. The
 * terminal itself is asked, because TamboUI goes by the variables of the environment, and does not know those of
 * Windows Terminal and of Visual Studio Code.
 */
public record Graphics(List<TerminalImageProtocol> protocols, int cellWidth, int cellHeight) {

	// tag::questions[]
	private static final String QUESTIONS =
			"\u001b_Gi=31,s=1,v=1,a=q,t=d,f=24;AAAA\u001b\\" // <1>
			+ "\u001b[16t" // <2>
			+ "\u001b[c"; // <3>

	private static final Pattern KITTY = Pattern.compile("\u001b_Gi=31;OK|^\u001b\\\\"); // <4>
	private static final Pattern CELL = Pattern.compile("\u001b\\[6;(\\d+);(\\d+)t");
	private static final Pattern DEVICE = Pattern.compile("\u001b\\[\\?([\\d;]+)c");
	// end::questions[]

	/** Milliseconds to wait for the first answer, and for one more after the last one. */
	private static final long PATIENCE = 1000;
	private static final long SILENCE = 100;

	// tag::ask[]
	public static Graphics ask(Terminal terminal) throws IOException {
		Attributes before = terminal.enterRawMode(); // <1>
		try {
			terminal.writer().print(QUESTIONS);
			terminal.writer().print("\r\u001b[K"); // <2>
			terminal.flush();
			StringBuilder answers = new StringBuilder();
			int character = terminal.reader().read(PATIENCE);
			while (character >= 0) {
				answers.append((char) character);
				boolean last = DEVICE.matcher(answers).find();
				character = terminal.reader().read(last ? SILENCE : PATIENCE); // <3>
			}
			return of(answers.toString());
		} finally {
			terminal.setAttributes(before);
		}
	}

	static Graphics of(String answers) {
		Matcher cell = CELL.matcher(answers);
		boolean measured = cell.find();
		return new Graphics(
				protocols(answers),
				measured ? Integer.parseInt(cell.group(2)) : 10,
				measured ? Integer.parseInt(cell.group(1)) : 20);
	}

	private static List<TerminalImageProtocol> protocols(String answers) {
		List<TerminalImageProtocol> ret = new ArrayList<>();
		if (KITTY.matcher(answers).find()) {
			ret.add(TerminalImageProtocol.KITTY);
		}
		Matcher device = DEVICE.matcher(answers);
		if (device.find() && Arrays.asList(device.group(1).split(";")).contains("4")) { // <4>
			ret.add(TerminalImageProtocol.SIXEL);
		}
		ret.add(TerminalImageProtocol.HALF_BLOCK); // <5>
		ret.add(TerminalImageProtocol.BRAILLE);
		return ret;
	}
	// end::ask[]

	/** The same terminal, with one way before the others, whatever it has answered. */
	Graphics first(TerminalImageProtocol protocol) {
		return new Graphics(
				Stream.concat(Stream.of(protocol), protocols.stream()).distinct().toList(),
				cellWidth,
				cellHeight);
	}

}
