package org.nasdanika.sdk.fieldnotes.terminal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import dev.tamboui.backend.jline3.JLineBackend;
import dev.tamboui.picocli.TuiMixin;
import dev.tamboui.style.Style;
import dev.tamboui.tui.TuiConfig;
import dev.tamboui.tui.TuiRunner;
import dev.tamboui.tui.event.KeyEvent;
import dev.tamboui.tui.event.TickEvent;
import picocli.CommandLine;
import picocli.CommandLine.Model.CommandSpec;

/**
 * The loop of TamboUI: when it draws, what happens to news from elsewhere, and what happens when drawing
 * fails.
 */
class LoopTests {

	private static CompletableFuture<Void> run(
			TuiConfig config, AtomicReference<TuiRunner> runner, AtomicReference<String> status) {
		return VirtualTerminal.start(() -> {
			try (TuiRunner tui = TuiRunner.create(config)) {
				runner.set(tui);
				tui.run(
						(event, r) -> {
							if (event instanceof KeyEvent key && key.isQuit()) {
								r.quit();
							}
							return true;
						},
						frame -> frame.buffer().setString(0, 0, status.get(), Style.EMPTY));
			}
			return null;
		});
	}

	// tag::news[]
	@Test
	void newsWaitsForTheNextEvent() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(40, 5)) {
			AtomicReference<String> status = new AtomicReference<>("on the shelf");
			AtomicReference<TuiRunner> runner = new AtomicReference<>();
			TuiConfig config = TuiConfig.builder()
					.backend(new JLineBackend(person.terminal()))
					.noTick()
					.build();
			CompletableFuture<Void> end = run(config, runner, status);
			person.await("on the shelf");

			runner.get().runOnRenderThread(() -> status.set("out")); // <1>
			Thread.sleep(500);
			assertThat(status.get()).isEqualTo("out");
			assertThat(person.screen().text()).isEqualTo("on the shelf"); // <2>

			runner.get().dispatch(TickEvent.of(0)); // <3>
			person.await(() -> person.screen().text().equals("out"), "the news");
			person.type("q");
			end.get(5, TimeUnit.SECONDS);
		}
	}
	// end::news[]

	@Test
	void withTicksItDoesNotWait() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(40, 5)) {
			AtomicReference<String> status = new AtomicReference<>("on the shelf");
			AtomicReference<TuiRunner> runner = new AtomicReference<>();
			TuiConfig config = TuiConfig.builder()
					.backend(new JLineBackend(person.terminal()))
					.build();
			CompletableFuture<Void> end = run(config, runner, status);
			person.await("on the shelf");
			runner.get().runOnRenderThread(() -> status.set("out"));
			person.await(() -> person.screen().text().equals("out"), "the news");

			int sent = person.sent().length();
			Thread.sleep(300); // Seven ticks or so, which draw the same again
			assertThat(person.sent()).hasSize(sent);
			person.type("q");
			end.get(5, TimeUnit.SECONDS);
		}
	}

	// tag::failure[]
	@Test
	void aScreenThatFailsEndsAsIfNothingHadHappened() throws Exception {
		try (VirtualTerminal person = new VirtualTerminal(60, 12)) {
			TuiConfig config = TuiConfig.builder()
					.backend(new JLineBackend(person.terminal()))
					.build();
			CompletableFuture<String> end = VirtualTerminal.start(() -> {
				try (TuiRunner runner = TuiRunner.create(config)) {
					runner.run((event, r) -> false, frame -> {
						throw new IllegalStateException("The shelf is on fire");
					});
				}
				return "all is well"; // <1>
			});
			person.await("The shelf is on fire"); // <2>
			person.type("q");
			assertThat(end.get(5, TimeUnit.SECONDS)).isEqualTo("all is well");
			assertThat(person.screen().text()).isEmpty(); // <3>
		}
	}
	// end::failure[]

	/** The description of the option says that 0 disables ticks. */
	@Test
	void noTicksCannotBeAskedForOnTheCommandLine() {
		TuiMixin mixin = new TuiMixin();
		new CommandLine(CommandSpec.create()).addMixin("tui", mixin).parseArgs("--tick-rate", "0");
		assertThat(mixin.toConfig().ticksEnabled()).isTrue();
	}

}
