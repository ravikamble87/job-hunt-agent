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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.CostSettings;
import com.jobhuntagent.app.settings.LlmSettings;
import com.jobhuntagent.domain.AgentType;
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

	private static final LlmSettings.Model LOCAL = new LlmSettings.Model(LlmProvider.OLLAMA, "qwen");

	private static final LlmSettings.Model CLAUDE = new LlmSettings.Model(LlmProvider.CLAUDE, "sonnet");

	private final JdbcClient jdbcClient;

	private final PlatformTransactionManager transactionManager;

	private final List<String> events = new ArrayList<>();

	private final AtomicInteger calls = new AtomicInteger();

	private Instant now = LATE_EVENING;

	private LlmException failure;

	/** Null for the usual choice. */
	private List<LlmSettings.Model> candidates;

	private LlmProvider broken;

	private volatile boolean slow;

	private final CountDownLatch finish = new CountDownLatch(1);

	@Autowired
	LlmClientTest(JdbcClient jdbcClient, PlatformTransactionManager transactionManager) {
		this.jdbcClient = jdbcClient;
		this.transactionManager = transactionManager;
	}

	@BeforeEach
	@AfterEach
	void clean() {
		jdbcClient.sql("DELETE FROM llm_cost_ledger").update();
		jdbcClient.sql("DELETE FROM verification").update();
	}

	@Test
	void aCallIsShownAndRecorded() throws Exception {
		assertThat(client(40).ask(recorder(), LlmRequest.text(LlmTask.RESEARCH, "Write")).text()).isEqualTo("Done");

		assertThat(events).containsExactly("prompt claude:sonnet Write", "reply claude:sonnet Done 0.170000");
		Map<String, Object> row = jdbcClient.sql("""
				SELECT provider, model, task_type, outcome, input_tokens, output_tokens, cost_inr,
				    duration_ms IS NOT NULL AS timed, agent, subject, prompt, reply FROM llm_cost_ledger
				""").query().singleRow();
		assertThat(row).containsEntry("provider", "CLAUDE")
			.containsEntry("model", "sonnet")
			.containsEntry("task_type", "RESEARCH")
			.containsEntry("outcome", "SUCCEEDED")
			.containsEntry("input_tokens", 10)
			.containsEntry("cost_inr", new BigDecimal("0.170000"))
			.containsEntry("timed", true)
			.containsEntry("agent", "EMAIL_DRAFTER")
			.containsEntry("subject", "job:1")
			.containsEntry("prompt", "Write")
			.containsEntry("reply", "Done");
	}

	@Test
	void theNextModelAnswersIfTheFirstCannot() throws Exception {
		candidates = List.of(LOCAL, CLAUDE);
		broken = LlmProvider.OLLAMA;

		ModelAnswer answer = client(40).ask(silent(), LlmRequest.text(LlmTask.SCORE, "Hi"));

		assertThat(answer.model()).isEqualTo(CLAUDE);
		assertThat(outcomes()).containsExactly("FAILED", "SUCCEEDED");
	}

	@Test
	void withoutAnyModelTheReasonIsClear() {
		candidates = List.of();

		assertThatExceptionOfType(LlmException.class)
			.isThrownBy(() -> client(40).ask(silent(), LlmRequest.text(LlmTask.SCORE, "Hi")))
			.withMessageStartingWith("No model is set up for this.");
	}

	/** Each call may cost 85 rupees, so of the 1000 at most 11 can be running at once. */
	@Test
	void parallelCallsNeverExceedTheLimitOfTheMonth() throws Exception {
		slow = true;
		LlmClient client = client(100);
		AtomicInteger refused = new AtomicInteger();
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			IntStream.range(0, 30).forEach(i -> executor.submit(() -> {
				try {
					client.ask(silent(), LlmRequest.text(LlmTask.RESEARCH, "Hi"));
				}
				catch (LlmException ex) {
					assertThat(ex).hasMessage("AI paused: The cost limit of 1000 rupees for this month is reached.");
					if (refused.incrementAndGet() == 19) {
						finish.countDown();
					}
				}
				return null;
			}));
		}

		assertThat(calls).hasValue(11);
		assertThat(refused).hasValue(19);
		// The real cost replaces the reserved one, so there is room again.
		slow = false;
		assertThat(client.ask(silent(), LlmRequest.text(LlmTask.RESEARCH, "Hi")).text()).isEqualTo("Done");
	}

	@Test
	void atTheLimitOfTheMonthTheLocalModelStillWorks() throws Exception {
		jdbcClient.sql("""
				INSERT INTO llm_cost_ledger (agent, provider, model, task_type, outcome, input_tokens, output_tokens, cost_inr, created_at)
				VALUES ('JOB_SCORER', 'CLAUDE', 'sonnet', 'DRAFT', 'SUCCEEDED', 0, 0, 990, '2026-12-01T00:00:00+05:30')
				""").update();
		LlmClient client = client(100);

		assertThatExceptionOfType(LlmException.class)
			.isThrownBy(() -> client.ask(silent(), LlmRequest.text(LlmTask.RESEARCH, "Hi")));
		assertThat(client.ask(silent(), LlmRequest.text(LlmTask.SCORE, "Hi")).text()).isEqualTo("Done");
		now = Instant.parse("2026-12-31T18:30:00Z"); // January in India
		assertThat(client.ask(silent(), LlmRequest.text(LlmTask.RESEARCH, "Hi")).text()).isEqualTo("Done");
	}

	@Test
	void parallelCallsNeverExceedTheDailyCap() throws Exception {
		LlmClient client = client(5);
		AtomicInteger answered = new AtomicInteger();
		AtomicInteger refused = new AtomicInteger();
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			IntStream.range(0, 40).forEach(i -> executor.submit(() -> {
				try {
					client.ask(silent(), LlmRequest.text(LlmTask.RESEARCH, "Hi"));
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
		LlmRequest request = LlmRequest.text(LlmTask.RESEARCH, "Hi");
		client.ask(silent(), request);
		assertThatExceptionOfType(LlmException.class).isThrownBy(() -> client.ask(recorder(), request))
			.withMessage("AI paused: Today's 1 questions to Claude are used up. More tomorrow.")
			.matches(LlmException::paused);
		assertThat(events).containsExactly("detail The AI is paused. Today's 1 questions to Claude are used up. More tomorrow.");

		now = Instant.parse("2026-12-18T18:30:00Z");
		assertThat(client.ask(silent(), request).text()).isEqualTo("Done");
	}

	@Test
	void theLocalModelHasNoCap() throws Exception {
		LlmClient client = client(0);

		assertThat(client.ask(silent(), LlmRequest.text(LlmTask.SCORE, "Hi")).text()).isEqualTo("Done");
	}

	@Test
	void afterALimitClaudeIsLeftAloneForAWhile() throws Exception {
		LlmClient client = client(40);
		LlmRequest request = LlmRequest.text(LlmTask.RESEARCH, "Hi");
		failure = new LlmException(LlmOutcome.LIMIT_REACHED, "Limit.");
		assertThatExceptionOfType(LlmException.class).isThrownBy(() -> client.ask(silent(), request))
			.withMessage("AI paused: Limit.");
		assertThatExceptionOfType(LlmException.class).isThrownBy(() -> client.ask(silent(), request));
		assertThat(calls).hasValue(1);
		assertThat(outcomes()).containsExactly("LIMIT_REACHED");

		// Others still work, and after the pause it is tried again.
		client.ask(silent(), LlmRequest.text(LlmTask.SCORE, "Hi"));
		failure = null;
		now = now.plus(Duration.ofMinutes(30));
		assertThat(client.ask(silent(), request).text()).isEqualTo("Done");
	}

	@Test
	void anOrdinaryFailureIsRecordedAndDoesNotPause() {
		LlmClient client = client(40);
		failure = new LlmException(LlmOutcome.FAILED, "Broken.");
		for (int i = 0; i < 2; i++) {
			assertThatExceptionOfType(LlmException.class)
				.isThrownBy(() -> client.ask(recorder(), LlmRequest.text(LlmTask.RESEARCH, "Hi")))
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
			"ck_llm_cost_ledger_agent, com.jobhuntagent.domain.AgentType",
			"ck_verification_agent, com.jobhuntagent.domain.AgentType",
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
				new LlmSettings.Claude(true, "unused", "sonnet", dailyCap, BigDecimal.ONE, Duration.ofSeconds(1), Duration.ofSeconds(1)),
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
				(task, webAccess, excluded) -> (candidates != null) ? candidates
						: List.of((task == LlmTask.SCORE) ? LOCAL : CLAUDE),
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
				if (provider == broken) {
					throw new LlmException(LlmOutcome.FAILED, "Broken.");
				}
				if (slow) {
					await(finish);
				}
				if (failure != null && provider == LlmProvider.CLAUDE) {
					throw failure;
				}
				return new LlmReply("Done", 10, 1, new BigDecimal("0.002"));
			}

		};
	}

	private static void await(CountDownLatch latch) {
		try {
			assertThat(latch.await(20, TimeUnit.SECONDS)).isTrue();
		}
		catch (InterruptedException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private Caller silent() {
		return new Caller(AgentType.EMAIL_DRAFTER, "job:1", new Recorder(new ArrayList<>()));
	}

	private Caller recorder() {
		return new Caller(AgentType.EMAIL_DRAFTER, "job:1", new Recorder(events));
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
