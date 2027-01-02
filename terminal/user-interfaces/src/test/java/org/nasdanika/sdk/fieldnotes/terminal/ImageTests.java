package org.nasdanika.sdk.fieldnotes.terminal;

import static dev.tamboui.image.capability.TerminalImageProtocol.BRAILLE;
import static dev.tamboui.image.capability.TerminalImageProtocol.HALF_BLOCK;
import static dev.tamboui.image.capability.TerminalImageProtocol.KITTY;
import static dev.tamboui.image.capability.TerminalImageProtocol.SIXEL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nasdanika.sdk.fieldnotes.terminal.image.BookCover;
import org.nasdanika.sdk.fieldnotes.terminal.image.Graphics;
import org.nasdanika.sdk.fieldnotes.terminal.image.ImageDemo;
import org.nasdanika.sdk.fieldnotes.terminal.image.LoansChart;
import org.nasdanika.sdk.fieldnotes.terminal.image.Picture;
import org.nasdanika.sdk.fieldnotes.terminal.library.ProgramTerminal;

import com.sun.net.httpserver.HttpServer;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.image.ImageData;
import dev.tamboui.image.protocol.SixelProtocol;
import dev.tamboui.layout.Rect;
import picocli.CommandLine;

/**
 * Pictures next to Markdown, as terminals of several kinds get them.
 */
class ImageTests {

	private static final String LEFT = "\u001b[D";
	private static final String RIGHT = "\u001b[C";

	// tag::answers[]
	private static final String WINDOWS_TERMINAL =
			"\u001b[6;20;10t\u001b[?61;4;6;7;14;21;22;23;24;28;32;42;52c"; // <1>
	private static final String KITTY_TERMINAL = "\u001b_Gi=31;OK\u001b\\\u001b[6;19;9t\u001b[?62;4;9;22c";
	private static final String VS_CODE_ON_WINDOWS = "\u001b\\\u001b[6;19;9t\u001b[?62;4;9;22c"; // <2>
	private static final String WITHOUT_PICTURES = "\u001b[?61;6;7;21;22;23;24;28;32;42c"; // <3>

	@Test
	void aTerminalSaysWhatItCanShow() throws Exception {
		assertThat(ask(WINDOWS_TERMINAL)).isEqualTo(new Graphics(
				List.of(SIXEL, HALF_BLOCK, BRAILLE), 10, 20));
		assertThat(ask(KITTY_TERMINAL)).isEqualTo(new Graphics(
				List.of(KITTY, SIXEL, HALF_BLOCK, BRAILLE), 9, 19));
		assertThat(ask(VS_CODE_ON_WINDOWS)).isEqualTo(ask(KITTY_TERMINAL));
		assertThat(ask(WITHOUT_PICTURES).protocols()).startsWith(HALF_BLOCK);
	}
	// end::answers[]

	@Test
	void aTerminalThatSaysNothing() throws Exception {
		assertThat(ask("").protocols()).startsWith(HALF_BLOCK);
	}

	private static Graphics ask(String answers) throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(80, 24)) {
			CompletableFuture<Graphics> ret = VirtualTerminal.start(() -> Graphics.ask(person.terminal()));
			answer(person, answers);
			return ret.get(5, TimeUnit.SECONDS);
		}
	}

	private static void answer(VirtualTerminal person, String answers) throws InterruptedException {
		person.await(() -> person.sent().contains("\u001b[c"), "The question");
		person.type(answers);
	}

	@TempDir
	private static Path directory;

	private static String web;

	@BeforeAll
	static void somethingInsteadOfTheWeb() throws IOException {
		Path file = directory.resolve("cover.png");
		ImageIO.write(new BookCover().draw(0, 0), "png", file.toFile());
		web = file.toString();
	}

	private static CompletableFuture<Integer> demo(VirtualTerminal person, String answers, String... args) throws Exception {
		CompletableFuture<Integer> ret = VirtualTerminal.start(
				() -> ImageDemo.commandLine(ProgramTerminal.of(person.terminal()), web).execute(args));
		answer(person, answers);
		return ret;
	}

	// tag::kitty[]
	@Test
	void theTerminalGetsThePictureAsItWasDrawn() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(120, 30)) {
			CompletableFuture<Integer> end = demo(person, KITTY_TERMINAL);
			person.await("Best month"); // <1>
			Received chart = Received.kitty(person.sent()).getFirst(); // <2>
			assertThat(chart.header()).contains("c=64,r=27");
			assertSame(chart.image(), new LoansChart().draw(64 * 9, 27 * 19)); // <3>

			person.type(VirtualTerminal.DOWN);
			person.type(RIGHT);
			person.await("Henry David Thoreau, 1854");
			List<Received> both = Received.kitty(person.sent());
			assertThat(both).hasSize(2); // <4>
			assertSame(both.getLast().image(), new BookCover().draw(0, 0));
			person.type("q");
			assertThat(end.get(5, TimeUnit.SECONDS)).isZero();
		}
	}
	// end::kitty[]

	// tag::sixel[]
	@Test
	void sixelHasFewColorsAndTheRightShape() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(120, 30)) {
			CompletableFuture<Integer> end = demo(person, WINDOWS_TERMINAL);
			person.await("Best month");
			Received chart = Received.sixel(person.sent()).getFirst();
			assertThat(chart.header()).isEqualTo("0;1;0q\"1;1;640;540"); // <1>
			assertThat(chart.image().getWidth()).isEqualTo(64 * 10); // <2>
			assertThat(chart.image().getHeight()).isEqualTo(27 * 20);
			// end::sixel[]
			Evidence.picture("image-chart", "ImageDemo", person.screen(), chart, 10, 20);
			// tag::sixel[]

			person.type(RIGHT);
			person.await("Henry David Thoreau, 1854");
			Received cover = Received.sixel(person.sent()).getLast();
			assertThat(difference(cover.image(), new BookCover().draw(0, 0))).isLessThan(8); // <3>
			// end::sixel[]
			Evidence.picture("image-cover", "ImageDemo", person.screen(), cover, 10, 20);
			person.type("q");
			assertThat(end.get(5, TimeUnit.SECONDS)).isZero();
			// tag::sixel[]
		}
	}
	// end::sixel[]

	// tag::blocks[]
	@Test
	void markdownNextToAPictureOfCharacters() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(110, 22)) {
			CompletableFuture<Integer> end = demo(person, WITHOUT_PICTURES);
			assertThat(person.await("Best month").text()) // <1>
					.contains("Loans in 2026", "Novels   678   88")
					.doesNotContain("The text says what it means");
			person.type(VirtualTerminal.DOWN.repeat(50)); // <2>
			person.await("[x] Count the loans");
			person.await("The text says what it means");
			person.type("\u001b[A".repeat(20));
			person.await("Loans in 2026"); // <3>
			person.type(RIGHT);
			person.await("Henry David Thoreau, 1854");
			person.await("\u2580"); // <4>
			// end::blocks[]
			assertThat(Received.kitty(person.sent())).isEmpty();
			assertThat(Received.sixel(person.sent())).isEmpty();
			person.type(LEFT);
			person.await("Loans in 2026");
			person.type("q");
			assertThat(end.get(5, TimeUnit.SECONDS)).isZero();
			// tag::blocks[]
		}
	}
	// end::blocks[]

	@Test
	void anotherWayToShowThePicture() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(120, 30)) {
			CompletableFuture<Integer> end = demo(person, WINDOWS_TERMINAL, "--protocol", "braille");
			person.await("p: BRAILLE");
			person.type("p");
			person.await("p: SIXEL");
			person.await(() -> Received.sixel(person.sent()).size() == 1, "The picture");
			person.type("p");
			person.await("p: HALF_BLOCK");
			person.await("\u2580");
			person.type("q");
			assertThat(end.get(5, TimeUnit.SECONDS)).isZero();
		}
	}

	@Test
	void aPictureOfYourOwn() throws Exception {
		Path text = Files.writeString(directory.resolve("ada.md"), "# Ada\n\nShe reads **everything**.\n");
		try (VirtualTerminal person = new VirtualTerminal(120, 30)) {
			CompletableFuture<Integer> end = demo(person, KITTY_TERMINAL, web, "--text", text.toString());
			person.await("She reads everything.");
			assertSame(Received.kitty(person.sent()).getFirst().image(), new BookCover().draw(0, 0));
			person.type("q");
			assertThat(end.get(5, TimeUnit.SECONDS)).isZero();
		}
	}

	@Test
	void whatCannotBeShown() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(120, 30)) {
			assertThat(complaint(ProgramTerminal.of(person.terminal()), "nobody.png")).contains("This cannot be shown", "nobody.png");
			assertThat(person.sent()).isEmpty();
		}
		assertThat(complaint(ProgramTerminal.none())).contains("There is no terminal");
	}

	private static String complaint(ProgramTerminal terminal, String... args) {
		StringWriter ret = new StringWriter();
		CommandLine command = ImageDemo.commandLine(terminal, web).setErr(new PrintWriter(ret));
		assertThat(command.execute(args)).isEqualTo(2);
		return ret.toString();
	}

	@Test
	void fromAServer() throws Exception {
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		ImageIO.write(new LoansChart().draw(300, 200), "png", png);
		HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/chart.png", exchange -> {
			exchange.sendResponseHeaders(200, png.size());
			try (var body = exchange.getResponseBody()) {
				body.write(png.toByteArray());
			}
		});
		server.start();
		try {
			String address = "http://localhost:" + server.getAddress().getPort();
			assertSame(Picture.load(address + "/chart.png").draw(0, 0), new LoansChart().draw(300, 200));
			assertThatThrownBy(() -> Picture.load(address + "/nothing.png")).hasMessageContaining("404");
		} finally {
			server.stop(0);
		}
	}

	// tag::plain[]
	@Test
	void sixelOfTamboUIDoesNotSayItsShape() throws Exception {
		BufferedImage gray = new BufferedImage(60, 90, BufferedImage.TYPE_INT_RGB);
		Arrays.fill(((DataBufferInt) gray.getRaster().getDataBuffer()).getData(), 0x646464);
		ByteArrayOutputStream sent = new ByteArrayOutputStream();
		Rect area = Rect.of(10, 5);
		new SixelProtocol().render(ImageData.fromBufferedImage(gray), area, Buffer.empty(area), sent);
		Received received = Received.sixel(sent.toString(StandardCharsets.US_ASCII)).getFirst();
		assertThat(received.header()).isEqualTo("0;1;0q"); // <1>
		assertThat(received.image().getRGB(20, 20)).isEqualTo(0xFF333333); // <2>
	}
	// end::plain[]

	private static void assertSame(BufferedImage actual, BufferedImage expected) {
		assertThat(actual.getWidth()).isEqualTo(expected.getWidth());
		assertThat(actual.getHeight()).isEqualTo(expected.getHeight());
		assertThat(pixels(actual)).isEqualTo(pixels(expected));
	}

	private static int[] pixels(BufferedImage image) {
		return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
	}

	/** How far the colors are from each other on average, in squares of 10 x 10 pixels, as an eye sees them from far away. */
	private static double difference(BufferedImage actual, BufferedImage expected) {
		ImageData one = tiny(actual);
		ImageData other = tiny(expected);
		double sum = 0;
		for (int y = 0; y < one.height(); y++) {
			for (int x = 0; x < one.width(); x++) {
				for (int shift = 0; shift < 24; shift += 8) {
					sum += Math.abs((one.pixelAt(x, y) >> shift & 0xFF) - (other.pixelAt(x, y) >> shift & 0xFF));
				}
			}
		}
		return sum / (3 * one.width() * one.height());
	}

	private static ImageData tiny(BufferedImage image) {
		ImageData ret = ImageData.fromBufferedImage(image);
		while (ret.width() > 80) {
			ret = ret.resize(ret.width() / 2, ret.height() / 2);
		}
		return ret.resize(36, 54);
	}

}
