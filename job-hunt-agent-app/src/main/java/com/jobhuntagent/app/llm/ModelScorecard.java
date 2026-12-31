package com.jobhuntagent.app.llm;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import com.jobhuntagent.app.settings.LlmSettings.Model;
import com.jobhuntagent.domain.LlmTask;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** How good, how expensive and how fast each model is for each kind of task. */
@Repository
public class ModelScorecard {

	/** Only verdicts of another model or of the rules about work that a model did. */
	record Quality(int checks, int passed) {
	}

	/** {@code seconds} and {@code costInr} are averages per answered call; null without any. */
	public record Row(String taskType, String model, int calls, int failed, int checks, int passed, BigDecimal costInr,
			BigDecimal seconds) {
	}

	private final JdbcClient jdbcClient;

	ModelScorecard(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	Optional<Quality> quality(LlmTask task, Model model) {
		return jdbcClient.sql("""
				SELECT count(*) AS checks, count(*) FILTER (WHERE verdict <> 'FAILED') AS passed
				FROM verification WHERE task_type = :task AND producer_model = :model HAVING count(*) > 0
				""").param("task", task.name()).param("model", model.label()).query(Quality.class).optional();
	}

	public List<Row> findAll() {
		return jdbcClient.sql("""
				WITH calls AS (
				    SELECT task_type, lower(provider) || ':' || model AS model, count(*) AS calls,
				        count(*) FILTER (WHERE outcome = 'FAILED') AS failed,
				        avg(cost_inr) FILTER (WHERE outcome = 'SUCCEEDED') AS cost_inr,
				        avg(duration_ms) FILTER (WHERE outcome = 'SUCCEEDED') / 1000 AS seconds
				    FROM llm_cost_ledger GROUP BY 1, 2
				), checks AS (
				    SELECT task_type, producer_model AS model, count(*) AS checks,
				        count(*) FILTER (WHERE verdict <> 'FAILED') AS passed
				    FROM verification WHERE producer_model IS NOT NULL GROUP BY 1, 2
				)
				SELECT c.task_type, c.model, c.calls, c.failed, COALESCE(v.checks, 0) AS checks,
				    COALESCE(v.passed, 0) AS passed, round(c.cost_inr, 2) AS cost_inr, round(c.seconds, 1) AS seconds
				FROM calls c LEFT JOIN checks v USING (task_type, model) ORDER BY c.task_type, c.calls DESC
				""").query(Row.class).list();
	}

}
