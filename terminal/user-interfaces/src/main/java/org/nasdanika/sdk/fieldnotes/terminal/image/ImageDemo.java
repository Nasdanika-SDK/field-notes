package org.nasdanika.sdk.fieldnotes.terminal.image;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import org.jline.terminal.Terminal;
import org.nasdanika.sdk.fieldnotes.terminal.image.Pages.Page;
import org.nasdanika.sdk.fieldnotes.terminal.library.ProgramTerminal;

import dev.tamboui.error.RuntimeIOException;
import dev.tamboui.image.capability.TerminalImageProtocol;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * Pictures and Markdown in a terminal: a chart, the cover of a book, a picture from the web, and one of
 * your own.
 */
@Command(
		name = "image-demo",
		mixinStandardHelpOptions = true,
		description = "Shows pictures next to Markdown in a terminal")
public class ImageDemo implements Callable<Integer> {

	private static final String KNOWLEDGE = "https://docs.nasdanika.org/images/nasdanika-knowledge.png";

	@Parameters(arity = "0..1", paramLabel = "PICTURE", description = "A file or an address, to be shown first")
	private String own;

	@Option(names = "--text", paramLabel = "FILE", description = "A Markdown file to show next to PICTURE")
	private Path text;

	@Option(names = "--protocol", description = "kitty, iterm2, sixel, half_block or braille. By default the terminal is asked.")
	private TerminalImageProtocol protocol;

	@Spec
	private CommandSpec spec;

	private final ProgramTerminal program;
	private final String web;

	private ImageDemo(ProgramTerminal program, String web) {
		this.program = program;
		this.web = web;
	}

	@Override
	public Integer call() throws Exception {
		Terminal terminal = program.open().orElseThrow(
				() -> new ParameterException(spec.commandLine(), "There is no terminal to show pictures in"));
		List<Page> pages = pages();
		Graphics graphics = Graphics.ask(terminal);
		if (protocol != null && protocol != TerminalImageProtocol.NONE) {
			graphics = graphics.first(protocol);
		}
		new Pages(terminal, graphics, pages).run();
		return 0;
	}

	private List<Page> pages() throws IOException, InterruptedException {
		List<Page> ret = new ArrayList<>();
		if (own != null) {
			try {
				ret.add(new Page(own, Picture.load(own), text == null ? "# " + own : Files.readString(text)));
			} catch (IOException | RuntimeIOException e) {
				throw new ParameterException(spec.commandLine(), "This cannot be shown: " + e);
			}
		}
		ret.add(new Page("A chart", new LoansChart(), resource("loans.md").replace("${table}", LoansChart.table())));
		ret.add(new Page("A cover", new BookCover(), resource("walden.md")));
		try {
			ret.add(new Page("From the web", Picture.load(web), resource("knowledge.md")));
		} catch (IOException e) {
			spec.commandLine().getErr().println("Without the picture from the web: " + e); // The others need no network
		}
		return ret;
	}

	private static String resource(String name) throws IOException {
		try (InputStream in = ImageDemo.class.getResourceAsStream(name)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	/** With any picture in the place of the one from the web, because a test should not need the network. */
	public static CommandLine commandLine(ProgramTerminal terminal, String web) {
		return new CommandLine(new ImageDemo(terminal, web)).setCaseInsensitiveEnumValuesAllowed(true);
	}

	public static void main(String[] args) throws IOException {
		System.setProperty("java.awt.headless", "true"); // Drawing needs no window
		int exitCode;
		try (ProgramTerminal terminal = new ProgramTerminal()) {
			exitCode = commandLine(terminal, KNOWLEDGE).execute(args);
		}
		System.exit(exitCode);
	}

}
