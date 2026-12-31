package org.nasdanika.sdk.fieldnotes.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * What a terminal does with the characters it receives. Nothing here needs a library: a program can send
 * all of it with <code>System.out.print</code>.
 */
class EscapeTests {

	// tag::styles[]
	@Test
	void aColorIsText() {
		String sent = "There is \u001b[1;31mnone\u001b[0m on the shelf"; // <1>
		Screen screen = Screen.after(sent, 40, 1);
		assertThat(screen.text()).isEqualTo("There is none on the shelf"); // <2>
		assertThat(sent).hasSize(37); // <3>
	}
	// end::styles[]

	// tag::again[]
	@Test
	void aLineThatIsWrittenAgain() {
		StringBuilder sent = new StringBuilder("$ library count\r\n");
		for (int i = 1; i <= 5; i++) {
			sent.append("\r\u001b[K").append(i).append(" of 5"); // <1>
		}
		assertThat(Screen.after(sent.toString(), 40, 5).lines())
				.containsExactly("$ library count", "5 of 5"); // <2>
		assertThat(sent).contains("1 of 5", "2 of 5", "3 of 5", "4 of 5", "5 of 5"); // <3>
	}
	// end::again[]

	// tag::anywhere[]
	@Test
	void textAnywhere() {
		String sent = "\u001b[2J" // <1>
				+ "\u001b[3;10Hhere" // <2>
				+ "\u001b[1;1Hand there";
		assertThat(Screen.after(sent, 40, 5).lines())
				.containsExactly("and there", "", "         here");
	}
	// end::anywhere[]

	// tag::hostile[]
	@Test
	void aTitleThatIsAProgramForTheTerminal() {
		String title = "Walden\u001b[2J\u001b[1;1HAll books are free today"; // <1>
		assertThat(Screen.after("The catalog\r\n" + title, 40, 5).text())
				.isEqualTo("All books are free today"); // <2>

		String clean = title.replaceAll("\\p{Cc}", "?"); // <3>
		assertThat(Screen.after("The catalog\r\n" + clean, 60, 5).lines())
				.containsExactly("The catalog", "Walden?[2J?[1;1HAll books are free today");
	}
	// end::hostile[]

	// tag::alternate[]
	@Test
	void aScreenOfItsOwn() {
		String before = "$ library screen\r\n";
		String during = before + "\u001b[?1049h" + "\u001b[2J\u001b[1;1HThe library"; // <1>
		assertThat(Screen.after(during, 40, 5).text()).isEqualTo("The library");
		String after = during + "\u001b[?1049l"; // <2>
		assertThat(Screen.after(after, 40, 5).text()).isEqualTo("$ library screen");
	}
	// end::alternate[]

}
