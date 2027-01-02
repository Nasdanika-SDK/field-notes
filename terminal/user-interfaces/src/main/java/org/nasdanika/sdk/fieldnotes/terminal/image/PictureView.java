package org.nasdanika.sdk.fieldnotes.terminal.image;

import java.io.OutputStream;
import java.util.List;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.image.Image;
import dev.tamboui.image.ImageData;
import dev.tamboui.image.capability.TerminalImageCapabilities;
import dev.tamboui.image.capability.TerminalImageProtocol;
import dev.tamboui.image.protocol.ImageProtocol;
import dev.tamboui.layout.Rect;
import dev.tamboui.widget.RawOutputCapable;
import dev.tamboui.widget.Widget;

/**
 * A picture in a part of the screen.
 */
class PictureView implements Widget, RawOutputCapable {

	private final Picture picture;
	private final Graphics graphics;
	private final ImageProtocol protocol;
	private List<Rect> sent;

	PictureView(Picture picture, Graphics graphics, TerminalImageProtocol protocol) {
		this.picture = picture;
		this.graphics = graphics;
		ImageProtocol plain = TerminalImageCapabilities.detect().protocolFor(protocol);
		this.protocol = switch (protocol) {
			case SIXEL -> new Sixels(graphics);
			case KITTY, ITERM2 -> new Measured(plain, graphics);
			default -> plain; // Characters, which have no pixels
		};
	}

	// tag::view[]
	@Override
	public void render(Rect area, Buffer buffer, OutputStream output) { // <1>
		List<Rect> place = List.of(buffer.area(), area);
		if (area.isEmpty() || protocol.requiresRawOutput() && place.equals(sent)) {
			return; // <2>
		}
		ImageData image = ImageData.fromBufferedImage(picture.draw( // <3>
				area.width() * graphics.cellWidth(),
				area.height() * graphics.cellHeight()));
		Image.builder()
				.data(protocol.handlesOwnScaling() ? image : smaller(image, area))
				.protocol(protocol) // <4>
				.build()
				.render(area, buffer, output);
		sent = place;
	}
	// end::view[]

	/** TamboUI shrinks in one step and looks at few of the pixels. In halves, each of them counts. */
	private ImageData smaller(ImageData image, Rect area) {
		int[] size = image.scaledDimensionsToFit(
				area.width() * protocol.resolution().widthMultiplier(),
				area.height() * protocol.resolution().heightMultiplier());
		ImageData ret = image;
		while (ret.width() > 2 * size[0] && ret.height() > 2 * size[1]) {
			ret = ret.resize(ret.width() / 2, ret.height() / 2);
		}
		return ret;
	}

	@Override
	public void render(Rect area, Buffer buffer) {
		render(area, buffer, null);
	}

}
