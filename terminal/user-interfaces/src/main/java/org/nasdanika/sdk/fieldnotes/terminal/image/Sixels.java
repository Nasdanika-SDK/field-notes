package org.nasdanika.sdk.fieldnotes.terminal.image;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.image.ImageData;
import dev.tamboui.image.protocol.SixelProtocol;
import dev.tamboui.layout.Rect;

/**
 * The Sixel of TamboUI 0.7.0, with what it leaves out: the middle of the area, the shape of a pixel, and
 * colors. TamboUI cuts each part of a color down to one of six values, 0, 51, 102 and so on. So they are chosen
 * here, and what one pixel has too much is taken from its neighbors.
 */
class Sixels extends Measured {

	private static final int STEP = 51;

	Sixels(Graphics graphics) {
		super(new SixelProtocol(), graphics);
	}

	// tag::sixels[]
	@Override
	public void render(ImageData image, Rect area, Buffer buffer, OutputStream output)
			throws IOException {
		int columns = Math.ceilDiv(image.width(), graphics.cellWidth());
		int rows = Math.ceilDiv(image.height(), graphics.cellHeight());
		Rect middle = new Rect(
				area.x() + Math.max(0, area.width() - columns) / 2,
				area.y() + Math.max(0, area.height() - rows) / 2,
				Math.min(columns, area.width()),
				Math.min(rows, area.height())); // <1>
		ByteArrayOutputStream picture = new ByteArrayOutputStream();
		protocol.render(ImageData.fromBufferedImage(dithered(image)), middle, buffer, picture); // <2>
		String size = "q\"1;1;" + image.width() + ";" + image.height(); // <3>
		output.write(picture.toString(StandardCharsets.US_ASCII)
				.replaceFirst("q", size)
				.getBytes(StandardCharsets.US_ASCII));
		output.flush();
	}
	// end::sixels[]

	/** The method of Floyd and Steinberg. */
	static BufferedImage dithered(ImageData image) {
		int width = image.width();
		int height = image.height();
		BufferedImage ret = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		float[][] now = new float[3][width + 2];
		for (int y = 0; y < height; y++) {
			float[][] next = new float[3][width + 2];
			for (int x = 0; x < width; x++) {
				int pixel = image.pixelAt(x, y);
				if (ImageData.alpha(pixel) < 128) {
					continue; // Nothing here, so the terminal can be seen
				}
				int color = 0xFF;
				for (int part = 0; part < 3; part++) {
					float wanted = (pixel >> 16 - 8 * part & 0xFF) + now[part][x + 1];
					int chosen = Math.clamp(Math.round(wanted / STEP), 0, 5) * STEP;
					float rest = wanted - chosen;
					now[part][x + 2] += rest * 7 / 16;
					next[part][x] += rest * 3 / 16;
					next[part][x + 1] += rest * 5 / 16;
					next[part][x + 2] += rest / 16;
					color = color << 8 | chosen;
				}
				ret.setRGB(x, y, color);
			}
			now = next;
		}
		return ret;
	}

}
