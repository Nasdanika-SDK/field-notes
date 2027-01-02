package org.nasdanika.sdk.fieldnotes.terminal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.export.ExportRequest;

/**
 * Writes what the note shows: texts, and screens as pictures.
 */
final class Evidence {

	private static final Path DIRECTORY = Path.of(System.getProperty("fieldnotes.target", "target"), "evidence");

	/** A text of the exporter's SVG that has a width: its start, x, y, width, the other attributes and the characters. */
	private static final Pattern TEXT = Pattern.compile(
			"(<text class=\"[^\"]+\") x=\"([\\d.]+)\"( y=\"[\\d.]+\") textLength=\"([\\d.]+)\"([^>]*>)([^<]+)</text>");

	/** Characters of boxes and bars and the bullet, or anything else. */
	private static final Pattern RUN = Pattern.compile("[\\u2022\\u2500-\\u259F]+|[^\\u2022\\u2500-\\u259F]+");

	/** The height of a row, and how far its top is above the line that letters stand on. */
	private static final double ROW = 24.4;
	private static final double COLUMN = 12.2;
	private static final double ASCENT = 18.5;
	private static final double LINE = 1.5;
	private static final char BULLET = '\u2022';

	private Evidence() {}

	static void write(String name, String text) {
		write(name, (text.replace("\r\n", "\n").stripTrailing() + "\n").getBytes(StandardCharsets.UTF_8));
	}

	static void write(String name, byte[] content) {
		try {
			Files.createDirectories(DIRECTORY);
			Files.write(DIRECTORY.resolve(name), content);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Escape sequences as something that can be read. */
	static String visible(String sent) {
		return sent.replace("\u001b", "ESC").replace("\r", "CR").replace("\n", "LF\n");
	}

	static void picture(String name, String title, Screen screen) {
		picture(name, title, screen.buffer());
	}

	/**
	 * A picture for the note. TamboUI's exporter loads a font from the network, which is taken out, and it
	 * trusts the font to have boxes and bars, which the font of the PDF does not have. They are drawn.
	 */
	static void picture(String name, String title, Buffer buffer) {
		String svg = ExportRequest.export(buffer)
				.svg()
				.options(options -> options.title(title).chrome(true).uniqueId(name))
				.toString()
				.replaceAll("(?s)@font-face\\s*\\{.*?\\}", "")
				.replace("font-family: Fira Code, monospace", "font-family: \"M+ 1mn\", \"Fira Code\", monospace");
		write(name + ".svg", drawn(svg));
	}

	/** The same with a picture that the terminal has received, in the cells where it is. */
	static void picture(String name, String title, Screen screen, Received received, int cellWidth, int cellHeight) {
		try {
			picture(name, title, screen);
			ByteArrayOutputStream png = new ByteArrayOutputStream();
			ImageIO.write(received.image(), "png", png);
			String image = String.format(Locale.ROOT,
					"<image x=\"%.1f\" y=\"%.1f\" width=\"%.1f\" height=\"%.1f\" preserveAspectRatio=\"none\" xlink:href=\"data:image/png;base64,%s\"/>",
					(received.column() - 1) * COLUMN,
					(received.row() - 1) * ROW + 1.5,
					received.image().getWidth() * COLUMN / cellWidth,
					received.image().getHeight() * ROW / cellHeight,
					Base64.getEncoder().encodeToString(png.toByteArray()));
			String svg = Files.readString(DIRECTORY.resolve(name + ".svg"))
					.replaceFirst("<svg ", "<svg xmlns:xlink=\"http://www.w3.org/1999/xlink\" ");
			int end = svg.lastIndexOf("</g>", svg.lastIndexOf("</g>") - 1); // Of the texts
			write(name + ".svg", svg.substring(0, end) + image + svg.substring(end));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Takes the characters of boxes and bars out of the texts, and puts shapes in their places. */
	private static String drawn(String svg) {
		return TEXT.matcher(svg).replaceAll(text -> {
			double x = Double.parseDouble(text.group(2));
			double y = Double.parseDouble(text.group(3).replaceAll("[^\\d.]", ""));
			double cell = Double.parseDouble(text.group(4)) / cells(text.group(6));
			StringBuilder ret = new StringBuilder();
			for (MatchResult run: RUN.matcher(text.group(6)).results().toList()) {
				int cells = cells(run.group());
				if (run.group().charAt(0) == BULLET || run.group().charAt(0) >= '\u2500' && run.group().charAt(0) <= '\u259F') {
					String type = text.group(1).replace("<text ", "");
					for (int i = 0; i < cells; i++) {
						ret.append(shape(run.group().charAt(i), type, x + i * cell, y - ASCENT, cell));
					}
				} else {
					ret.append(String.format(Locale.ROOT, "%s x=\"%.1f\"%s textLength=\"%.1f\"%s%s</text>",
							text.group(1), x, text.group(3), cell * cells, text.group(5), run.group()));
				}
				x += cell * cells;
			}
			return Matcher.quoteReplacement(ret.toString());
		});
	}

	private static String shape(char character, String type, double x, double y, double cell) {
		double middle = x + (cell - LINE) / 2;
		double center = y + (ROW - LINE) / 2;
		String left = rectangle(type, x, center, (cell + LINE) / 2, LINE);
		String right = rectangle(type, middle, center, (cell + LINE) / 2, LINE);
		String up = rectangle(type, middle, y, LINE, (ROW + LINE) / 2);
		String down = rectangle(type, middle, center, LINE, (ROW + LINE) / 2);
		if (character >= '\u2581' && character <= '\u2588') { // From an eighth to a whole cell, from below
			double height = ROW * (character - '\u2580') / 8;
			return rectangle(type, x, y + ROW - height, cell, height);
		}
		if (character >= '\u2589' && character <= '\u258F') { // From seven eighths to one, from the left
			return rectangle(type, x, y, cell * ('\u2590' - character) / 8, ROW);
		}
		return switch (character) {
			case '\u2500' -> left + right;
			case '\u2502' -> up + down;
			case '\u250C', '\u256D' -> right + down; // The second one is round
			case '\u2510', '\u256E' -> left + down;
			case '\u2514', '\u2570' -> up + right;
			case '\u2518', '\u256F' -> up + left;
			case '\u2550' -> rectangle(type, x, center - LINE, cell, LINE) + rectangle(type, x, center + LINE, cell, LINE);
			case BULLET -> rectangle(type, middle - LINE, center - LINE, 3 * LINE, 3 * LINE);
			case '\u2580' -> rectangle(type, x, y, cell, ROW / 2);
			default -> throw new IllegalArgumentException("How is this drawn? " + (int) character);
		};
	}

	private static String rectangle(String type, double x, double y, double width, double height) {
		return String.format(Locale.ROOT, "<rect %s x=\"%.2f\" y=\"%.2f\" width=\"%.2f\" height=\"%.2f\"/>",
				type, x, y, width + 0.2, height + 0.2); // A little more, so that there is no gap between two
	}

	private static int cells(String run) {
		return run.replaceAll("&[^;]+;", " ").length();
	}

}
