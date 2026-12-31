package com.jobhuntagent.app.llm;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.settings.LlmSettings.Model;
import com.jobhuntagent.domain.LlmOutcome;
import com.jobhuntagent.domain.LlmProvider;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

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

	/** For models that cost something. {@code mostPerCall} is what one call can cost at most, in rupees. */
	record Limits(int callsPerDay, BigDecimal mostPerCall, BigDecimal perMonth) {
	}

	/**
	 * Writes the row before the call. It is stored with the most the call can cost, so that calls
	 * at the same time cannot exceed the limit of the month together. {@code limits} is null for a
	 * model without any.
	 * @throws LlmException if a limit is reached; the message is for the user
	 */
	long start(Caller caller, Model model, LlmRequest request, Limits limits) throws LlmException {
		Started started = transaction.execute(status -> insert(caller, model, request, limits));
		if (started.refusal() != null) {
			throw new LlmException(LlmOutcome.LIMIT_REACHED, started.refusal());
		}
		return started.id();
	}

	/** The estimated cost of this month in India, with the calls that are going on. */
	BigDecimal spentThisMonth() {
		LocalDate firstDay = BusinessTime.dateOf(clock.instant()).withDayOfMonth(1);
		return jdbcClient.sql("SELECT COALESCE(sum(cost_inr), 0) FROM llm_cost_ledger WHERE created_at >= :start")
			.param("start", firstDay.atStartOfDay(BusinessTime.ZONE).toOffsetDateTime())
			.query(BigDecimal.class)
			.single();
	}

	int callsToday(LlmProvider provider) {
		return jdbcClient
			.sql("SELECT count(*) FROM llm_cost_ledger WHERE provider = :provider AND created_at >= :dayStart")
			.param("provider", provider.name())
			.param("dayStart", BusinessTime.startOfDay(clock.instant()).atOffset(ZoneOffset.UTC))
			.query(Integer.class)
			.single();
	}

	/** A call that is still open when the app starts was cut off. Its reserved cost stays, which is the careful side. */
	@EventListener(ApplicationReadyEvent.class)
	void closeAbandoned() {
		jdbcClient.sql("UPDATE llm_cost_ledger SET outcome = 'FAILED' WHERE outcome = 'RUNNING'").update();
	}

	private record Started(long id, String refusal) {
	}

	private Started insert(Caller caller, Model model, LlmRequest request, Limits limits) {
		if (limits != null) {
			// Held until the commit: two calls at the same time must not both count the same rows.
			jdbcClient.sql("SELECT pg_advisory_xact_lock(hashtext('llm_limits'))").query(rs -> {
			});
			if (callsToday(model.provider()) >= limits.callsPerDay()) {
				return new Started(0, "Today's " + limits.callsPerDay() + " questions to "
						+ StringUtils.capitalize(model.provider().name().toLowerCase()) + " are used up. More tomorrow.");
			}
			if (spentThisMonth().add(limits.mostPerCall()).compareTo(limits.perMonth()) > 0) {
				return new Started(0, "The cost limit of " + limits.perMonth().toPlainString()
						+ " rupees for this month is reached.");
			}
		}
		return new Started(jdbcClient.sql("""
				INSERT INTO llm_cost_ledger (agent, subject, provider, model, task_type, outcome, prompt, input_tokens,
				    output_tokens, cost_inr, created_at)
				VALUES (:agent, :subject, :provider, :model, :task, 'RUNNING', :prompt, 0, 0, :cost, :now)
				RETURNING id
				""")
			.param("agent", caller.agent().name())
			.param("subject", caller.subject())
			.param("provider", model.provider().name())
			.param("model", model.model())
			.param("task", request.task().name())
			.param("prompt", storable(request.prompt()))
			.param("cost", (limits != null) ? limits.mostPerCall() : BigDecimal.ZERO)
			.param("now", clock.instant().atOffset(ZoneOffset.UTC))
			.query(Long.class)
			.single(), null);
	}

	/** PostgreSQL cannot store the NUL character, which does occur in text from outside. */
	private static String storable(String text) {
		return (text != null) ? text.replace('\0', '\uFFFD') : null;
	}

	void finish(long id, LlmOutcome outcome, String reply, int inputTokens, int outputTokens, BigDecimal costInr,
			Duration duration) {
		transaction.executeWithoutResult(status -> jdbcClient.sql("""
				UPDATE llm_cost_ledger SET outcome = :outcome, reply = :reply, input_tokens = :input, output_tokens = :output,
				    cost_inr = :cost, duration_ms = :duration
				WHERE id = :id
				""")
			.param("id", id)
			.param("outcome", outcome.name())
			.param("reply", storable(reply), Types.VARCHAR)
			.param("input", inputTokens)
			.param("output", outputTokens)
			.param("cost", costInr)
			.param("duration", duration.toMillis())
			.update());
	}

}
