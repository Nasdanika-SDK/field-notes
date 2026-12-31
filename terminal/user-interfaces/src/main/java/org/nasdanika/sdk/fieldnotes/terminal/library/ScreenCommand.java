package org.nasdanika.sdk.fieldnotes.terminal.library;

import java.io.IOException;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

import org.jline.terminal.Terminal;

import dev.tamboui.backend.jline3.JLineBackend;
import dev.tamboui.css.engine.StyleEngine;
import dev.tamboui.picocli.TuiMixin;
import dev.tamboui.toolkit.app.ToolkitRunner;
import dev.tamboui.tui.TuiConfig;
import dev.tamboui.tui.error.ErrorAction;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Spec;

// tag::screen[]
@Command(name = "screen", description = "The library on a screen")
class ScreenCommand implements Callable<Integer> {

	@Mixin
	private TuiMixin options; // <1>

	@ParentCommand
	private LibraryCommand parent;

	@Spec
	private CommandSpec spec;

	@Override
	public Integer call() throws Exception {
		Terminal terminal = parent.terminal.open().orElseThrow( // <2>
				() -> new ParameterException(
						spec.commandLine(), "There is no terminal to draw a screen in"));
		AtomicReference<Throwable> failure = new AtomicReference<>();
		TuiConfig config = options.toConfig().toBuilder()
				.backend(new JLineBackend(terminal)) // <3>
				.errorHandler((error, context) -> { // <4>
					failure.set(error.cause());
					return ErrorAction.QUIT_IMMEDIATELY;
				})
				.build();
		LibraryScreen screen = new LibraryScreen(parent.library);
		try (var runner = ToolkitRunner.builder().config(config).styleEngine(styles()).build()) {
			runner.run(screen::render); // <5>
		}
		if (failure.get() != null) {
			throw new IllegalStateException("The screen has failed", failure.get());
		}
		return 0;
	}
	// end::screen[]

	// tag::styles[]
	static StyleEngine styles() throws IOException {
		StyleEngine styles = StyleEngine.create();
		styles.loadStylesheet("/org/nasdanika/sdk/fieldnotes/terminal/library/library.tcss");
		return styles;
	}
	// end::styles[]

}
