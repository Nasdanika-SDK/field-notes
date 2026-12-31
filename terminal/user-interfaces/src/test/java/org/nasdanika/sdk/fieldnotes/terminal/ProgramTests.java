package org.nasdanika.sdk.fieldnotes.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.Console;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.nasdanika.sdk.fieldnotes.terminal.library.LibraryCommand;

/**
 * Programs of their own, started by a program. They have no terminal, as in a pipeline or on a build
 * server.
 */
class ProgramTests {

	private record Ended(int exitCode, String out, String err) {}

	private static Ended java(Class<?> main, String... arguments) throws Exception {
		List<String> command = new ArrayList<>(List.of(
				Path.of(System.getProperty("java.home"), "bin", "java").toString(),
				"-XX:TieredStopAtLevel=1",
				"-cp", System.getProperty("java.class.path"),
				main.getName()));
		command.addAll(List.of(arguments));
		Process process = new ProcessBuilder(command).start();
		process.getOutputStream().close();
		String out = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		String err = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
		assertThat(process.waitFor(20, TimeUnit.SECONDS)).isTrue();
		return new Ended(process.exitValue(), out, err);
	}

	/** Prints what Java knows about its terminal. */
	public static class Asks {

		public static void main(String[] args) {
			System.out.print(System.console() != null && System.console().isTerminal());
		}

	}

	// tag::console[]
	@Test
	void aProgramWithoutATerminal() throws Exception {
		assertThat(java(Asks.class).out()).isEqualTo("false"); // <1>
	}

	@Test
	void whatJavaHas() {
		String methods = Stream.of(Console.class.getDeclaredMethods()) // <2>
				.filter(method -> Modifier.isPublic(method.getModifiers()))
				.map(Method::getName)
				.distinct()
				.sorted()
				.collect(Collectors.joining(", "));
		// end::console[]
		Evidence.write("console.txt", methods);
		// tag::console[]
		assertThat(methods).doesNotContainIgnoringCase("size").doesNotContainIgnoringCase("cursor");
	}
	// end::console[]

	// tag::pipeline[]
	@Test
	void theProgramInAPipeline() throws Exception {
		Ended books = java(LibraryCommand.class, "books");
		assertThat(books.exitCode()).isZero();
		assertThat(books.out()).contains("Walden").doesNotContain("\u001b"); // <1>

		Ended count = java(LibraryCommand.class, "count", "--pause", "0");
		assertThat(count.out().strip()).isEqualTo("5 of 5 on the shelf"); // <2>

		Ended screen = java(LibraryCommand.class, "screen");
		assertThat(screen.exitCode()).isEqualTo(2); // <3>
		assertThat(screen.out()).isEmpty();
		assertThat(screen.err()).contains("There is no terminal to draw a screen in");
	}
	// end::pipeline[]

	@Test
	void theLibraryIsAskedNothing() throws Exception {
		assertThat(java(LibraryCommand.class).exitCode()).isEqualTo(2);
	}

}
