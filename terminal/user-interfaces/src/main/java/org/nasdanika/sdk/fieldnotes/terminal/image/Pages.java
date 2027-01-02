package org.nasdanika.sdk.fieldnotes.terminal.image;

import static dev.tamboui.toolkit.Toolkit.column;
import static dev.tamboui.toolkit.Toolkit.panel;
import static dev.tamboui.toolkit.Toolkit.row;
import static dev.tamboui.toolkit.Toolkit.text;
import static dev.tamboui.toolkit.Toolkit.widget;

import java.util.List;

import org.jline.terminal.Terminal;

import dev.tamboui.backend.jline3.JLineBackend;
import dev.tamboui.buffer.Buffer;
import dev.tamboui.layout.Rect;
import dev.tamboui.markdown.MarkdownView;
import dev.tamboui.toolkit.app.ToolkitApp;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.event.EventResult;
import dev.tamboui.tui.TuiConfig;
import dev.tamboui.tui.event.KeyEvent;

/**
 * Pages with a picture on the left and a text in Markdown on the right.
 */
class Pages extends ToolkitApp {

	record Page(String title, Picture picture, String markdown) {}

	private final Terminal terminal;
	private final Graphics graphics;
	private final List<Page> pages;

	private int page;
	private int protocol;
	private int scroll;
	private PictureView picture;

	Pages(Terminal terminal, Graphics graphics, List<Page> pages) {
		this.terminal = terminal;
		this.graphics = graphics;
		this.pages = pages;
		picture = view();
	}

	@Override
	protected TuiConfig configure() {
		return TuiConfig.builder().backend(new JLineBackend(terminal)).noTick().build();
	}

	// tag::render[]
	@Override
	protected Element render() {
		Page now = pages.get(page);
		return column(
				row(
						panel(now.title(), widget(picture).fill()).rounded().percent(55), // <1>
						panel(widget(this::markdown).fill()).rounded().fill())
						.fill(),
				text(status()).length(1))
				.id("pages")
				.focusable()
				.onKeyEvent(this::key);
	}

	private void markdown(Rect area, Buffer buffer) {
		MarkdownView.Builder text = MarkdownView.builder().source(pages.get(page).markdown()); // <2>
		int hidden = text.build().computeHeight(area.width()) - area.height();
		scroll = Math.clamp(scroll, 0, Math.max(0, hidden)); // <3>
		text.scroll(scroll).build().render(area, buffer);
	}
	// end::render[]

	private String status() {
		return " " + (page + 1) + " of " + pages.size()
				+ "   left, right: page   up, down: text   p: " + graphics.protocols().get(protocol)
				+ ", " + graphics.cellWidth() + " x " + graphics.cellHeight() + " pixels in a cell   q: quit";
	}

	private EventResult key(KeyEvent event) {
		if (event.isRight()) {
			page = (page + 1) % pages.size();
			turn();
		} else if (event.isLeft()) {
			page = (page + pages.size() - 1) % pages.size();
			turn();
		} else if (event.isChar('p')) {
			protocol = (protocol + 1) % graphics.protocols().size();
			turn();
		} else if (event.isDown()) {
			scroll++;
		} else if (event.isUp()) {
			scroll--;
		} else {
			return EventResult.UNHANDLED;
		}
		return EventResult.HANDLED;
	}

	// tag::turn[]
	private void turn() {
		scroll = 0;
		picture = view();
		runner().tuiRunner().terminal().clear(); // <1>
	}

	private PictureView view() {
		return new PictureView(
				pages.get(page).picture(), graphics, graphics.protocols().get(protocol));
	}
	// end::turn[]

}
