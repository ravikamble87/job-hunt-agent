package com.jobhuntagent.app.llm;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.settings.CostSettings;
import com.jobhuntagent.app.settings.LlmSettings;
import com.jobhuntagent.app.settings.LlmSettings.Model;
import com.jobhuntagent.domain.LlmProvider;
import com.jobhuntagent.domain.LlmTask;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class ScorecardModelRouterTest extends ModelRouterContractTest {

	private final JdbcClient jdbcClient;

	private final PaidServices paidServices;

	@Autowired
	ScorecardModelRouterTest(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
		this.paidServices = new PaidServices(jdbcClient, new CostSettings(BigDecimal.TEN, true, BigDecimal.TEN),
				Clock.systemUTC());
	}

	@Override
	ModelRouter router() {
		return router(null, false);
	}

	@Test
	void aModelThatIsOftenWrongMovesBack() {
		verdicts("PASSED", 6);
		verdicts("FAILED", 3);
		// Nine verdicts are too few to tell.
		assertThat(router().candidates(LlmTask.DRAFT, false, Set.of())).containsExactly(PRIMARY, CLAUDE);

		verdicts("FAILED", 1);
		assertThat(router().candidates(LlmTask.DRAFT, false, Set.of())).containsExactly(CLAUDE, PRIMARY);
		// It may still be good at something else.
		assertThat(router().candidates(LlmTask.SCORE, false, Set.of())).containsExactly(PRIMARY, CLAUDE);
	}

	@Test
	void aPinnedModelIsTheOnlyOneUnlessItWouldJudgeItself() {
		ModelRouter router = router(CLAUDE, false);

		assertThat(router.candidates(LlmTask.DRAFT, false, Set.of())).containsExactly(CLAUDE);
		assertThat(router.candidates(LlmTask.VERIFY, false, Set.of())).containsExactly(CLAUDE);
		assertThat(router.candidates(LlmTask.VERIFY, false, Set.of(CLAUDE))).containsExactly(VERIFIER, PRIMARY);
	}

	@Test
	void aPaidServiceNeedsTheApprovalOfTheUser() {
		ModelRouter router = router(null, true);
		assertThat(router.candidates(LlmTask.DRAFT, false, Set.of())).containsExactly(PRIMARY);

		paidServices.allow("CLAUDE");
		assertThat(router.candidates(LlmTask.DRAFT, false, Set.of())).containsExactly(PRIMARY, CLAUDE);

		paidServices.forbid("CLAUDE");
		assertThat(router.candidates(LlmTask.DRAFT, false, Set.of())).containsExactly(PRIMARY);
	}

	@Test
	void theScorecardShowsQualityCostAndSpeed() {
		verdicts("PASSED", 3);
		verdicts("FAILED", 1);
		jdbcClient.sql("""
				INSERT INTO llm_cost_ledger (agent, provider, model, task_type, outcome, input_tokens, output_tokens, cost_inr, duration_ms)
				VALUES ('EMAIL_DRAFTER', 'OLLAMA', 'qwen', 'DRAFT', 'SUCCEEDED', 1, 1, 0, 2000),
				    ('EMAIL_DRAFTER', 'OLLAMA', 'qwen', 'DRAFT', 'SUCCEEDED', 1, 1, 0, 3000),
				    ('EMAIL_DRAFTER', 'OLLAMA', 'qwen', 'DRAFT', 'FAILED', 0, 0, 0, 9000)
				""").update();

		assertThat(new ModelScorecard(jdbcClient).findAll()).containsExactly(new ModelScorecard.Row("DRAFT", "ollama:qwen",
				3, 1, 4, 3, new BigDecimal("0.00"), new BigDecimal("2.5")));
	}

	private ModelRouter router(Model pinned, boolean claudeCostsMoney) {
		LlmSettings settings = new LlmSettings(new LlmSettings.Pinned(null, null, null, pinned, pinned),
				new LlmSettings.Claude(true, "unused", "sonnet", 40, BigDecimal.ONE, Duration.ofSeconds(1), Duration.ofSeconds(1)),
				new LlmSettings.Ollama("http://unused", "qwen", "llama"), new LlmSettings.Gemini(false, null, "gemini"));
		return new ScorecardModelRouter(List.of(gateway(LlmProvider.OLLAMA, true, false),
				gateway(LlmProvider.GEMINI, false, false), gateway(LlmProvider.CLAUDE, true, claudeCostsMoney)), settings,
				new ModelScorecard(jdbcClient), paidServices);
	}

	private void verdicts(String verdict, int count) {
		jdbcClient.sql("""
				INSERT INTO verification (subject, agent, task_type, producer_model, verdict, problems, created_at)
				SELECT 'job:1', 'EMAIL_DRAFTER', 'DRAFT', 'ollama:qwen', :verdict, '[]', now()
				FROM generate_series(1, :count)
				""").param("verdict", verdict).param("count", count).update();
	}

	private static LlmGateway gateway(LlmProvider provider, boolean configured, boolean paid) {
		return new LlmGateway() {

			@Override
			public LlmProvider provider() {
				return provider;
			}

			@Override
			public boolean configured() {
				return configured;
			}

			@Override
			public boolean paid() {
				return paid;
			}

			@Override
			public LlmReply call(String model, LlmRequest request) {
				throw new UnsupportedOperationException();
			}

		};
	}

}
