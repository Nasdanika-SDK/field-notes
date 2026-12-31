package org.nasdanika.sdk.fieldnotes.terminal.library;

import java.io.IOException;
import java.util.Optional;

import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;
import org.jline.utils.InfoCmp.Capability;

/**
 * The terminal of the program, if it has one. It is opened by the first command that needs more than
 * lines of text, and it stays open until the program ends, because there is only one.
 */
public class ProgramTerminal implements AutoCloseable {

	private Terminal terminal;

	// tag::open[]
	/** Empty in a pipeline, in a scheduled job, and on a build server. */
	public Optional<Terminal> open() {
		if (terminal == null) {
			try {
				terminal = TerminalBuilder.builder().system(true).dumb(false).build(); // <1>
			} catch (IOException | IllegalStateException e) {
				return Optional.empty(); // <2>
			}
		}
		return Optional.of(terminal);
	}
	// end::open[]

	// tag::rows[]
	/** A display leaves the cursor below its rows. This goes back up and erases them. */
	static void giveBack(Terminal terminal, int rows) {
		terminal.puts(Capability.parm_up_cursor, rows);
		terminal.puts(Capability.clr_eos);
		terminal.flush();
	}
	// end::rows[]

	@Override
	public void close() throws IOException {
		if (terminal != null) {
			terminal.close();
		}
	}

	/** A terminal that is there already, as in a test. */
	public static ProgramTerminal of(Terminal terminal) {
		ProgramTerminal ret = new ProgramTerminal();
		ret.terminal = terminal;
		return ret;
	}

	/** No terminal, whatever there is. */
	public static ProgramTerminal none() {
		return new ProgramTerminal() {

			@Override
			public Optional<Terminal> open() {
				return Optional.empty();
			}

		};
	}

}
