package org.nasdanika.sdk.fieldnotes.terminal;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

/**
 * A picture that a terminal has received, and the cells where it is. This is how a test can see it.
 */
record Received(int row, int column, BufferedImage image, String header) {

	private static final Pattern PLACE = Pattern.compile("\u001b\\[(\\d+);(\\d+)H$");
	private static final Pattern KITTY = Pattern.compile("\u001b_G([^;\u001b]*);([^\u001b]*)\u001b\\\\");
	private static final Pattern SIXEL = Pattern.compile("\u001bP([\\d;]*)q([^\u001b]*)\u001b\\\\");
	private static final Pattern SIXEL_PART = Pattern.compile(
			"#(\\d+);2;(\\d+);(\\d+);(\\d+)|#(\\d+)|!(\\d+)([?-~])|([?-~])|([$-])|\"([\\d;]+)");

	/** Kitty gets a PNG in pieces. */
	static List<Received> kitty(String sent) throws IOException {
		List<Received> ret = new ArrayList<>();
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		int[] place = null;
		String header = null;
		Matcher piece = KITTY.matcher(sent);
		while (piece.find()) {
			if (piece.group(1).startsWith("a=T")) {
				place = place(sent, piece.start());
				header = piece.group(1);
				png.reset();
			}
			if (place != null) {
				png.write(Base64.getDecoder().decode(piece.group(2)));
				if (piece.group(1).endsWith("m=0")) {
					ret.add(new Received(place[0], place[1], ImageIO.read(new ByteArrayInputStream(png.toByteArray())), header));
					place = null;
				}
			}
		}
		return ret;
	}

	/** Sixel has a letter for six pixels below each other, in one color. */
	static List<Received> sixel(String sent) {
		List<Received> ret = new ArrayList<>();
		Matcher picture = SIXEL.matcher(sent);
		while (picture.find()) {
			BufferedImage canvas = new BufferedImage(2000, 2000, BufferedImage.TYPE_INT_ARGB);
			int[] colors = new int[256];
			int color = 0;
			int x = 0;
			int y = 0;
			int width = 0;
			int height = 0;
			String size = "";
			Matcher part = SIXEL_PART.matcher(picture.group(2));
			while (part.find()) {
				if (part.group(1) != null) {
					colors[Integer.parseInt(part.group(1))] = 0xFF000000 | percent(part, 2) << 16 | percent(part, 3) << 8 | percent(part, 4);
				} else if (part.group(5) != null) {
					color = colors[Integer.parseInt(part.group(5))];
				} else if (part.group(9) != null) {
					x = 0;
					y += part.group(9).equals("-") ? 6 : 0;
				} else if (part.group(10) != null) {
					size = "\"" + part.group(10);
				} else {
					int times = part.group(6) == null ? 1 : Integer.parseInt(part.group(6));
					int bits = (part.group(6) == null ? part.group(8) : part.group(7)).charAt(0) - '?';
					for (; times > 0; times--, x++) {
						for (int bit = 0; bit < 6; bit++) {
							if ((bits >> bit & 1) == 1) {
								canvas.setRGB(x, y + bit, color);
								width = Math.max(width, x + 1);
								height = Math.max(height, y + bit + 1);
							}
						}
					}
				}
			}
			int[] place = place(sent, picture.start());
			ret.add(new Received(place[0], place[1], canvas.getSubimage(0, 0, width, height), picture.group(1) + "q" + size));
		}
		return ret;
	}

	private static int percent(Matcher part, int group) {
		return Math.round(Integer.parseInt(part.group(group)) * 255 / 100f);
	}

	/** Where the cursor was sent just before. */
	private static int[] place(String sent, int end) {
		Matcher place = PLACE.matcher(sent.substring(Math.max(0, end - 12), end));
		if (!place.find()) {
			throw new AssertionError("A picture without a place");
		}
		return new int[] { Integer.parseInt(place.group(1)), Integer.parseInt(place.group(2)) };
	}

}
