package org.nasdanika.sdk.fieldnotes.terminal.library;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import dev.tamboui.layout.Size;
import dev.tamboui.toolkit.app.ToolkitTestRunner;
import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.tui.pilot.Pilot;

/**
 * The screen without a terminal: keys go in, and the library is what has changed.
 */
class LibraryScreenTests {

	// tag::pilot[]
	@Test
	void aLoanOnTheScreen() throws Exception {
		Library town = Library.town(LocalDate.of(2027, 1, 4));
		LibraryScreen screen = new LibraryScreen(town);
		try (var test = ToolkitTestRunner.runTest(screen::render, new Size(80, 16))) { // <1>
			Pilot pilot = test.pilot();
			pilot.press(KeyCode.DOWN); // <2>
			assertThat(screen.selected().id()).isEqualTo("moby");

			pilot.press('l');
			assertThat(pilot.hasElement("form-field-member")).isTrue(); // <3>
			pilot.press(KeyCode.TAB);
			pilot.press("a", "d", "a");
			pilot.press(KeyCode.ENTER);

			assertThat(town.loan(screen.selected())).isPresent();
			assertThat(screen.isLending()).isFalse();
		}
	}
	// end::pilot[]

}
