package com.jobhuntagent.app.llm;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.jobhuntagent.app.settings.LlmSettings;
import com.jobhuntagent.domain.LlmOutcome;
import com.jobhuntagent.domain.LlmTask;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class ClaudeCliGatewayContractTest extends LlmGatewayContractTest {

	private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

	@TempDir
	private Path folder;

	@Override
	LlmGateway gateway(Situation situation) {
		return gateway(situation.name(), Duration.ofSeconds(30));
	}

	private LlmGateway gateway(String situation, Duration timeout) {
		return new ClaudeCliGateway(List.of(JAVA, "-cp", System.getProperty("java.class.path"),
				FakeClaude.class.getName(), situation),
				new LlmSettings.Claude(true, "unused", "sonnet", 40, new BigDecimal("0.50"), timeout, timeout), folder.resolve("work"), JSON);
	}

	@Test
	void signedOutAndLimitsAreRecognised() {
		assertOutcome(Situation.SIGNED_OUT, LlmOutcome.SIGNED_OUT);
		assertOutcome(Situation.LIMIT_REACHED, LlmOutcome.LIMIT_REACHED);
	}

	@Test
	void aMissingProgramIsExplained() {
		LlmGateway missing = new ClaudeCliGateway(List.of("no-such-program"),
				new LlmSettings.Claude(true, "unused", "sonnet", 40, BigDecimal.ONE, Duration.ofSeconds(5), Duration.ofSeconds(5)), folder, JSON);

		assertThatExceptionOfType(LlmException.class)
			.isThrownBy(() -> missing.call("m", LlmRequest.text(LlmTask.DRAFT, "Hi")))
			.withMessageContaining("Is it installed?");
	}

	@Test
	void aCallThatTakesTooLongIsEndedWithItsProcess() {
		assertThatExceptionOfType(LlmException.class)
			.isThrownBy(() -> gateway("SLEEPS", Duration.ofSeconds(2)).call("m", LlmRequest.text(LlmTask.DRAFT, "Hi")))
			.withMessageContaining("within 2 seconds");
		assertNoChildLeft();
	}

	@Test
	void stoppingTheStepEndsTheProcess() throws Exception {
		AtomicReference<Throwable> thrown = new AtomicReference<>();
		Thread step = Thread.ofVirtual().start(() -> {
			try {
				gateway("SLEEPS", Duration.ofSeconds(30)).call("m", LlmRequest.text(LlmTask.DRAFT, "Hi"));
			}
			catch (Exception ex) {
				thrown.set(ex);
			}
		});
		Thread.sleep(1000);
		step.interrupt();

		assertThat(step.join(Duration.ofSeconds(5))).isTrue();
		assertThat(thrown.get()).isInstanceOf(InterruptedException.class);
		assertNoChildLeft();
	}

	private static void assertNoChildLeft() {
		assertThat(ProcessHandle.current().descendants().filter(child -> {
			child.onExit().orTimeout(5, TimeUnit.SECONDS).exceptionally(ex -> child).join();
			return child.isAlive() && child.info().command().filter(JAVA::equalsIgnoreCase).isPresent();
		})).isEmpty();
	}

}
