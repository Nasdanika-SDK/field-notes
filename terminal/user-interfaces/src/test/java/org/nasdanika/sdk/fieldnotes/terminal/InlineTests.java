package org.nasdanika.sdk.fieldnotes.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import org.junit.jupiter.api.Test;

import dev.tamboui.backend.jline3.JLineBackend;
import dev.tamboui.inline.InlineDisplay;
import dev.tamboui.style.Style;

/**
 * A few rows of a terminal, and what is left of them.
 */
class InlineTests {

	/** Three rows, with the cursor in one of them, that are to be cleared at the end. */
	private static Screen afterThreeRows(int cursor) throws IOException {
		try (VirtualTerminal person = new VirtualTerminal(40, 10)) {
			person.terminal().writer().print("$ before\n");
			try (InlineDisplay display = InlineDisplay
					.withBackend(3, new JLineBackend(person.terminal()))
					.clearOnClose()) {
				display.render(
						(area, buffer) -> {
							buffer.setString(0, 0, "one", Style.EMPTY);
							buffer.setString(0, 1, "two", Style.EMPTY);
							buffer.setString(0, 2, "three", Style.EMPTY);
						},
						3, 0, cursor);
			}
			person.terminal().writer().print("$ after\n");
			person.terminal().flush();
			return person.screen();
		}
	}

	// tag::cleared[]
	@Test
	void rowsThatAreClearedAndNotGivenBack() throws IOException {
		assertThat(afterThreeRows(0).lines()) // <1>
				.containsExactly("$ before", "", "", "", "$ after"); // <2>
		assertThat(afterThreeRows(2).lines()) // <3>
				.containsExactly("$ before", "one", "two", "", "$ after"); // <4>
	}
	// end::cleared[]

}
