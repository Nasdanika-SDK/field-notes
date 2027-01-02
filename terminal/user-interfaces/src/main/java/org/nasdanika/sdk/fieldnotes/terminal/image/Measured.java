package org.nasdanika.sdk.fieldnotes.terminal.image;

import java.io.IOException;
import java.io.OutputStream;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.image.ImageData;
import dev.tamboui.image.capability.TerminalImageProtocol;
import dev.tamboui.image.protocol.ImageProtocol;
import dev.tamboui.layout.Rect;

/**
 * A way to show pictures that knows how large a cell is. TamboUI 0.7.0 takes 8 x 16 pixels for every terminal, so
 * a picture comes out too small, or a little too narrow.
 */
class Measured implements ImageProtocol {

	final ImageProtocol protocol;
	final Graphics graphics;

	Measured(ImageProtocol protocol, Graphics graphics) {
		this.protocol = protocol;
		this.graphics = graphics;
	}

	@Override
	public Resolution resolution() {
		return new Resolution(graphics.cellWidth(), graphics.cellHeight());
	}

	@Override
	public void render(ImageData image, Rect area, Buffer buffer, OutputStream output) throws IOException {
		protocol.render(image, area, buffer, output);
	}

	@Override
	public boolean requiresRawOutput() {
		return protocol.requiresRawOutput();
	}

	@Override
	public boolean handlesOwnScaling() {
		return protocol.handlesOwnScaling();
	}

	@Override
	public String name() {
		return protocol.name();
	}

	@Override
	public TerminalImageProtocol protocolType() {
		return protocol.protocolType();
	}

}
