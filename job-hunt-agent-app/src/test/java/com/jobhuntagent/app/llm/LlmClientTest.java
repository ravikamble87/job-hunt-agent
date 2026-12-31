package com.jobhuntagent.app.llm;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.CostSettings;
import com.jobhuntagent.app.settings.LlmSettings;
import com.jobhuntagent.domain.LlmOutcome;
import com.jobhuntagent.domain.LlmProvider;
import com.jobhuntagent.domain.LlmTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

// Not @Transactional: the ledger commits on its own, and the parallel calls need real commits.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class LlmClientTest {

	/** 23:30 in India on the 18th; the day there ends half an hour later, at 18:30 UTC. */
	private static final Instant LATE_EVENING = Instant.parse("2026-12-18T18:00:00Z");

	private final JdbcClient jdbcClient;

	private final PlatformTransactionManager transactionManager;

	private final List<String> events = new ArrayList<>();

	private final AtomicInteger calls = new AtomicInteger();

	private Instant now = LATE_EVENING;

	private LlmException failure;

	private long runId;

	@Autowired
	LlmClientTest(JdbcClient jdbcClient, PlatformTransactionManager transactionManager) {
		this.jdbcClient = jdbcClient;
		this.transactionManager = transactionManager;
	}

	@BeforeEach
	void insertRun() {
		clean();
		runId = jdbcClient.sql("""
				INSERT INTO daily_run (run_date, mode, trigger_type, status, deadline_at)
				VALUES ('2026-12-18', 'FULL', 'MANUAL', 'RUNNING', now() + interval '30 minutes') RETURNING id
				""").query(Long.class).single();
		jdbcClient.sql("INSERT INTO run_step (run_id, step_no, name, status) VALUES (:run, 5, 'Deep research', 'RUNNING')")
			.param("run", runId)
			.update();
	}

	@AfterEach
	void clean() {
		jdbcClient.sql("DELETE FROM llm_cost_ledger").update();
		jdbcClient.sql("DELETE FROM daily_run").update();
	}

	@Test
	void aCallIsShownAndRecorded() throws Exception {
		assertThat(client(40).ask(runId, 5, recorder(), LlmRequest.text(LlmTask.DRAFT, "Write"))).isEqualTo("Done");

		assertThat(events).containsExactly("prompt claude:sonnet Write", "reply claude:sonnet Done 0.170000");
		Map<String, Object> row = jdbcClient.sql("""
				SELECT provider, model, task_type, outcome, input_tokens, output_tokens, cost_inr,
				    duration_ms IS NOT NULL AS timed, step_id IS NOT NULL AS has_step FROM llm_cost_ledger
				""").query().singleRow();
		assertThat(row).containsEntry("provider", "CLAUDE")
			.containsEntry("model", "sonnet")
			.containsEntry("task_type", "DRAFT")
			.containsEntry("outcome", "SUCCEEDED")
			.containsEntry("input_tokens", 10)
			.containsEntry("cost_inr", new BigDecimal("0.170000"))
			.containsEntry("timed", true)
			.containsEntry("has_step", true);
	}

	@ParameterizedTest
	@CsvSource({ "SCORE, ollama:qwen", "EXTRACT, ollama:qwen", "RESEARCH, claude:sonnet", "DRAFT, claude:sonnet",
			"VERIFY, ollama:llama" })
	void eachTaskHasItsModel(LlmTask task, String model) throws Exception {
		client(40).ask(runId, null, recorder(), LlmRequest.text(task, "Hi"));

		assertThat(events).first().isEqualTo("prompt " + model + " Hi");
	}

	@Test
	void parallelCallsNeverExceedTheDailyCap() throws Exception {
		LlmClient client = client(5);
		AtomicInteger answered = new AtomicInteger();
		AtomicInteger refused = new AtomicInteger();
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			IntStream.range(0, 40).forEach(i -> executor.submit(() -> {
				try {
					client.ask(runId, null, silent(), LlmRequest.text(LlmTask.DRAFT, "Hi"));
					answered.incrementAndGet();
				}
				catch (LlmException ex) {
					refused.incrementAndGet();
				}
				return null;
			}));
		}

		assertThat(answered).hasValue(5);
		assertThat(refused).hasValue(35);
		assertThat(calls).hasValue(5);
	}

	@Test
	void theCapStartsAgainAtMidnightInIndia() throws Exception {
		LlmClient client = client(1);
		LlmRequest request = LlmRequest.text(LlmTask.DRAFT, "Hi");
		client.ask(runId, null, silent(), request);
		assertThatExceptionOfType(LlmException.class).isThrownBy(() -> client.ask(runId, null, recorder(), request))
			.withMessage("AI paused: Today's 1 questions to Claude are used up. More tomorrow.")
			.matches(LlmException::paused);
		assertThat(events).containsExactly("detail The AI is paused. Today's 1 questions to Claude are used up. More tomorrow.");

		now = Instant.parse("2026-12-18T18:30:00Z");
		assertThat(client.ask(runId, null, silent(), request)).isEqualTo("Done");
	}

	@Test
	void theLocalModelHasNoCap() throws Exception {
		LlmClient client = client(0);

		assertThat(client.ask(runId, null, silent(), LlmRequest.text(LlmTask.SCORE, "Hi"))).isEqualTo("Done");
	}

	@Test
	void afterALimitClaudeIsLeftAloneForAWhile() throws Exception {
		LlmClient client = client(40);
		LlmRequest request = LlmRequest.text(LlmTask.DRAFT, "Hi");
		failure = new LlmException(LlmOutcome.LIMIT_REACHED, "Limit.");
		assertThatExceptionOfType(LlmException.class).isThrownBy(() -> client.ask(runId, null, silent(), request))
			.withMessage("AI paused: Limit.");
		assertThatExceptionOfType(LlmException.class).isThrownBy(() -> client.ask(runId, null, silent(), request));
		assertThat(calls).hasValue(1);
		assertThat(outcomes()).containsExactly("LIMIT_REACHED");

		// Others still work, and after the pause it is tried again.
		client.ask(runId, null, silent(), LlmRequest.text(LlmTask.SCORE, "Hi"));
		failure = null;
		now = now.plus(Duration.ofMinutes(30));
		assertThat(client.ask(runId, null, silent(), request)).isEqualTo("Done");
	}

	@Test
	void anOrdinaryFailureIsRecordedAndDoesNotPause() {
		LlmClient client = client(40);
		failure = new LlmException(LlmOutcome.FAILED, "Broken.");
		for (int i = 0; i < 2; i++) {
			assertThatExceptionOfType(LlmException.class)
				.isThrownBy(() -> client.ask(runId, null, recorder(), LlmRequest.text(LlmTask.DRAFT, "Hi")))
				.withMessage("Broken.");
		}
		assertThat(calls).hasValue(2);
		assertThat(outcomes()).containsExactly("FAILED", "FAILED");
		assertThat(events).contains("detail The AI could not answer.");
	}

	@Test
	void onlyWebToolsCanBeAllowed() {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new LlmRequest(LlmTask.RESEARCH, "Hi", null, Set.of("Bash")));
	}

	@ParameterizedTest
	@CsvSource({ "ck_llm_cost_ledger_provider, com.jobhuntagent.domain.LlmProvider",
			"ck_llm_cost_ledger_task_type, com.jobhuntagent.domain.LlmTask",
			"ck_llm_cost_ledger_outcome, com.jobhuntagent.domain.LlmOutcome" })
	void valuesInTheDatabaseMatchTheJavaEnums(String constraint, Class<? extends Enum<?>> type) {
		String definition = jdbcClient.sql("SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = :name"
				+ " AND connamespace = current_schema()::regnamespace").param("name", constraint).query(String.class).single();

		assertThat(Pattern.compile("'([^']+)'").matcher(definition).results().map((MatchResult match) -> match.group(1)))
			.containsExactlyInAnyOrderElementsOf(Arrays.stream(type.getEnumConstants()).map(Enum::name).toList());
	}

	private List<String> outcomes() {
		return jdbcClient.sql("SELECT outcome FROM llm_cost_ledger ORDER BY id").query(String.class).list();
	}

	private LlmClient client(int dailyCap) {
		LlmSettings settings = new LlmSettings(new LlmSettings.Pinned(null, null, null, null, null),
				new LlmSettings.Claude(true, "unused", "sonnet", dailyCap, BigDecimal.ONE, Duration.ofSeconds(1)),
				new LlmSettings.Ollama("http://unused", "qwen", "llama"), new LlmSettings.Gemini(false, null, "gemini"));
		CostSettings cost = new CostSettings(new BigDecimal("1000"), true, new BigDecimal("85"));
		Clock clock = new Clock() {

			@Override
			public ZoneOffset getZone() {
				return ZoneOffset.UTC;
			}

			@Override
			public Clock withZone(java.time.ZoneId zone) {
				return this;
			}

			@Override
			public Instant instant() {
				return now;
			}

		};
		return new LlmClient(List.of(gateway(LlmProvider.CLAUDE), gateway(LlmProvider.OLLAMA)),
				new LlmLedger(jdbcClient, transactionManager, clock), settings, cost, clock);
	}

	private LlmGateway gateway(LlmProvider provider) {
		return new LlmGateway() {

			@Override
			public LlmProvider provider() {
				return provider;
			}

			@Override
			public LlmReply call(String model, LlmRequest request) throws LlmException {
				calls.incrementAndGet();
				if (failure != null && provider == LlmProvider.CLAUDE) {
					throw failure;
				}
				return new LlmReply("Done", 10, 1, new BigDecimal("0.002"));
			}

		};
	}

	private RunEvents silent() {
		return new Recorder(new ArrayList<>());
	}

	private RunEvents recorder() {
		return new Recorder(events);
	}

	private record Recorder(List<String> events) implements RunEvents {

		@Override
		public void say(String message) {
			events.add("say " + message);
		}

		@Override
		public void detail(String message, Object detail) {
			events.add("detail " + message);
		}

		@Override
		public void toolCall(String message, String tool, Object input, Object output) {
			events.add("tool " + message);
		}

		@Override
		public void check(String message, boolean passed, Object detail) {
			events.add("check " + message);
		}

		@Override
		public void prompt(String model, String prompt, Object inputs) {
			events.add("prompt " + model + " " + prompt);
		}

		@Override
		public void modelReply(ModelReply reply) {
			events.add("reply " + reply.model() + " " + reply.text() + " " + reply.costInr());
		}

	}

}
