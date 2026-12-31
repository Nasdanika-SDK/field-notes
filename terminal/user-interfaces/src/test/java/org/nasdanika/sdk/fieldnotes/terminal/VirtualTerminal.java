package org.nasdanika.sdk.fieldnotes.terminal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.jline.terminal.Attributes;
import org.jline.terminal.Size;
import org.jline.terminal.impl.LineDisciplineTerminal;

/**
 * A terminal in memory: keys go in as the bytes that a terminal sends for them, and what a program writes
 * comes out as the bytes that a terminal receives.
 */
class VirtualTerminal implements AutoCloseable {

	static final String DOWN = "\u001b[B";
	/** The same key has another name after a program has sent <code>ESC[?1h</code>, as a line reader does. */
	static final String UP_AT_A_PROMPT = "\u001bOA";
	static final String ENTER = "\r";
	static final String TAB = "\t";
	static final String ESCAPE = "\u001b";
	static final String CTRL_C = "\u0003";

	private final ByteArrayOutputStream sent = new ByteArrayOutputStream();
	private final LineDisciplineTerminal terminal;

	VirtualTerminal(int columns, int rows) {
		try {
			terminal = new LineDisciplineTerminal("note", "xterm-256color", sent, StandardCharsets.UTF_8);
			terminal.setSize(new Size(columns, rows));
			Attributes attributes = terminal.getAttributes();
			attributes.setOutputFlag(Attributes.OutputFlag.OPOST, true);
			attributes.setOutputFlag(Attributes.OutputFlag.ONLCR, true); // A new line begins at the left
			terminal.setAttributes(attributes);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	LineDisciplineTerminal terminal() {
		return terminal;
	}

	/** Presses keys. */
	void type(String keys) {
		try {
			terminal.processInputBytes(keys.getBytes(StandardCharsets.UTF_8));
			terminal.flush();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Everything that a terminal would have received so far. */
	String sent() {
		return sent.toString(StandardCharsets.UTF_8);
	}

	/** What it shows. */
	Screen screen() {
		return Screen.after(sent(), terminal.getWidth(), terminal.getHeight());
	}

	/** Waits until the text is on the screen, and returns this screen. */
	Screen await(String text) throws InterruptedException {
		Screen[] found = new Screen[1];
		await(() -> (found[0] = screen()).text().contains(text), text);
		return found[0];
	}

	void await(BooleanSupplier condition, String what) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
		while (!condition.getAsBoolean()) {
			if (System.nanoTime() > deadline) {
				throw new AssertionError("Waited for: " + what + "\n" + screen().text());
			}
			Thread.sleep(10);
		}
	}

	/** Runs a program at this terminal, while the test is the person. */
	static <T> CompletableFuture<T> start(Callable<T> program) {
		CompletableFuture<T> ret = new CompletableFuture<>();
		Thread.ofPlatform().daemon().name("program").start(() -> {
			try {
				ret.complete(program.call());
			} catch (Throwable e) {
				ret.completeExceptionally(e);
			}
		});
		return ret;
	}

	@Override
	public void close() throws IOException {
		terminal.close();
	}

}
