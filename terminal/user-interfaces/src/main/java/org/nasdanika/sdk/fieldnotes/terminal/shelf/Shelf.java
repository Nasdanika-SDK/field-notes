package org.nasdanika.sdk.fieldnotes.terminal.shelf;

import static dev.tamboui.toolkit.Toolkit.column;
import static dev.tamboui.toolkit.Toolkit.list;
import static dev.tamboui.toolkit.Toolkit.text;

import java.util.List;

import dev.tamboui.toolkit.app.ToolkitApp;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.elements.ListElement;

/**
 * A program with TamboUI and nothing else: no command line, and no terminal in the code.
 */
// tag::shelf[]
public class Shelf extends ToolkitApp {

	private static final List<String> TITLES =
			List.of("Walden", "Moby-Dick", "The War of the Worlds");

	private final ListElement<?> titles = list(TITLES) // <1>
			.title("Shelf")
			.highlightSymbol("> ");

	@Override
	protected Element render() { // <2>
		return column(
				titles.fill(),
				text("You look at " + TITLES.get(titles.selected()) + ". q to leave")
						.length(1));
	}

	public static void main(String[] args) throws Exception {
		new Shelf().run(); // <3>
	}

}
// end::shelf[]
