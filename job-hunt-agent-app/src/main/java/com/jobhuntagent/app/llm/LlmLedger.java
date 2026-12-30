package com.jobhuntagent.app.llm;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.OptionalLong;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.domain.LlmOutcome;
import com.jobhuntagent.domain.LlmProvider;
import com.jobhuntagent.domain.LlmTask;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** One row per model call. Its own transactions, so a call stays counted if the step rolls back. */
@Repository
class LlmLedger {

	private final JdbcClient jdbcClient;

	private final TransactionTemplate transaction;

	private final Clock clock;

	LlmLedger(JdbcClient jdbcClient, PlatformTransactionManager transactionManager, Clock clock) {
		this.transaction = new TransactionTemplate(transactionManager);
		this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.jdbcClient = jdbcClient;
		this.clock = clock;
	}

	/**
	 * Writes the row before the call, or nothing if the provider already had {@code dailyCap}
	 * calls today; null means no cap. {@code runId} and {@code stepNo} are null for
	 * work outside of them.
	 */
	OptionalLong start(Long runId, Integer stepNo, LlmProvider provider, String model, LlmTask task, Integer dailyCap) {
		return transaction.execute(status -> insert(runId, stepNo, provider, model, task, dailyCap));
	}

	private OptionalLong insert(Long runId, Integer stepNo, LlmProvider provider, String model, LlmTask task,
			Integer dailyCap) {
		Instant now = clock.instant();
		if (dailyCap != null) {
			// Held until the commit: two calls at the same time must not both count the same rows.
			jdbcClient.sql("SELECT pg_advisory_xact_lock(hashtext('llm_daily_cap_' || :provider))")
				.param("provider", provider.name())
				.query(rs -> {
				});
			int calls = jdbcClient
				.sql("SELECT count(*) FROM llm_cost_ledger WHERE provider = :provider AND created_at >= :dayStart")
				.param("provider", provider.name())
				.param("dayStart", BusinessTime.startOfDay(now).atOffset(ZoneOffset.UTC))
				.query(Integer.class)
				.single();
			if (calls >= dailyCap) {
				return OptionalLong.empty();
			}
		}
		return OptionalLong.of(jdbcClient.sql("""
				INSERT INTO llm_cost_ledger (run_id, step_id, provider, model, task_type, outcome, input_tokens,
				    output_tokens, cost_inr, created_at)
				VALUES (CAST(:runId AS bigint), (SELECT id FROM run_step WHERE run_id = CAST(:runId AS bigint) AND step_no = CAST(:stepNo AS smallint)),
				    :provider, :model, :task, 'RUNNING', 0, 0, 0, :now)
				RETURNING id
				""")
			.param("runId", runId)
			.param("stepNo", stepNo)
			.param("provider", provider.name())
			.param("model", model)
			.param("task", task.name())
			.param("now", now.atOffset(ZoneOffset.UTC))
			.query(Long.class)
			.single());
	}

	void finish(long id, LlmOutcome outcome, int inputTokens, int outputTokens, BigDecimal costInr,
			Duration duration) {
		transaction.executeWithoutResult(status -> jdbcClient.sql("""
				UPDATE llm_cost_ledger SET outcome = :outcome, input_tokens = :input, output_tokens = :output,
				    cost_inr = :cost, duration_ms = :duration
				WHERE id = :id
				""")
			.param("id", id)
			.param("outcome", outcome.name())
			.param("input", inputTokens)
			.param("output", outputTokens)
			.param("cost", costInr)
			.param("duration", duration.toMillis())
			.update());
	}

}
