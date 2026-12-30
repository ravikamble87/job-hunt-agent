package com.jobhuntagent.app.run;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.jobhuntagent.domain.DailyStep;
import com.jobhuntagent.domain.RunMode;
import com.jobhuntagent.domain.RunStatus;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Writes the progress of a run. Every write checks that the attempt still owns the run, so
 * one that overslept its deadline cannot overwrite the attempt that replaced it.
 */
@Repository
class RunRepository {

	/** One attempt at a run. The deadline is new for every attempt and so identifies it. */
	record Attempt(long runId, LocalDate runDate, RunMode mode, OffsetDateTime deadlineAt) {
	}

	/** The run was resumed or closed by someone else; this attempt has to stop. */
	static class AttemptLostException extends RuntimeException {

		AttemptLostException(Attempt attempt) {
			super("Run " + attempt.runId() + " no longer belongs to the attempt with deadline " + attempt.deadlineAt());
		}

	}

	static final String OWNED = " id = :runId AND status = 'RUNNING' AND deadline_at = :deadlineAt ";

	private final JdbcClient jdbcClient;

	RunRepository(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	Attempt findAttempt(long runId) {
		return jdbcClient.sql("SELECT id, run_date, mode, deadline_at FROM daily_run WHERE id = :runId")
			.param("runId", runId)
			.query(RunRepository::attempt)
			.single();
	}

	/** Outputs of the steps that are complete, by step number; a resume does not repeat these. */
	Map<Integer, String> findSucceededOutputs(long runId) {
		Map<Integer, String> outputs = new HashMap<>();
		jdbcClient.sql("SELECT step_no, output_json FROM run_step WHERE run_id = :runId AND status = 'SUCCEEDED'")
			.param("runId", runId)
			.query(rs -> {
				outputs.put(rs.getInt("step_no"), rs.getString("output_json"));
			});
		return outputs;
	}

	/** A repeated step reuses its row: the attempt number goes up and the old result goes. */
	void startStep(Attempt attempt, DailyStep step, String inputJson, Instant now) {
		int rows = jdbcClient.sql("""
				INSERT INTO run_step AS s (run_id, step_no, name, status, input_json, started_at)
				SELECT id, :stepNo, :name, 'RUNNING', CAST(:input AS jsonb), :now
				FROM daily_run WHERE""" + OWNED + """
				ON CONFLICT (run_id, step_no) DO UPDATE
				SET name = EXCLUDED.name, status = EXCLUDED.status, input_json = EXCLUDED.input_json,
				    started_at = EXCLUDED.started_at, attempt = s.attempt + 1,
				    output_json = NULL, error_message = NULL, finished_at = NULL
				""")
			.param("runId", attempt.runId())
			.param("deadlineAt", attempt.deadlineAt())
			.param("stepNo", step.number())
			.param("name", step.title())
			.param("input", inputJson)
			.param("now", now.atOffset(ZoneOffset.UTC))
			.update();
		requireOwned(rows, attempt);
	}

	void finishStep(Attempt attempt, DailyStep step, RunStatus status, String outputJson, String message,
			Instant now) {
		int rows = jdbcClient.sql("""
				UPDATE run_step
				SET status = :status, output_json = CAST(:output AS jsonb), error_message = :message, finished_at = :now
				WHERE step_no = :stepNo AND run_id = (SELECT id FROM daily_run WHERE""" + OWNED + ")")
			.param("runId", attempt.runId())
			.param("deadlineAt", attempt.deadlineAt())
			.param("stepNo", step.number())
			.param("status", status.name())
			.param("output", outputJson)
			.param("message", message)
			.param("now", now.atOffset(ZoneOffset.UTC))
			.update();
		requireOwned(rows, attempt);
	}

	void finishRun(Attempt attempt, RunStatus status, String message, Instant now) {
		int rows = jdbcClient
			.sql("UPDATE daily_run SET status = :status, error_message = :message, finished_at = :now WHERE" + OWNED)
			.param("runId", attempt.runId())
			.param("deadlineAt", attempt.deadlineAt())
			.param("status", status.name())
			.param("message", message)
			.param("now", now.atOffset(ZoneOffset.UTC))
			.update();
		requireOwned(rows, attempt);
	}

	/** Runs whose process died, locked until the caller's transaction has closed them. */
	List<Attempt> findOverdueAttempts(Instant now) {
		return jdbcClient.sql("""
				SELECT id, run_date, mode, deadline_at FROM daily_run
				WHERE status = 'RUNNING' AND deadline_at <= :now ORDER BY id FOR UPDATE
				""").param("now", now.atOffset(ZoneOffset.UTC)).query(RunRepository::attempt).list();
	}

	/** Closes runs whose process died, together with the step it was in. Returns how many. */
	int failOverdueRuns(String message, Instant now) {
		return jdbcClient.sql("""
				WITH overdue AS (
				    UPDATE daily_run SET status = 'FAILED', error_message = :message, finished_at = :now
				    WHERE status = 'RUNNING' AND deadline_at <= :now
				    RETURNING id
				), steps AS (
				    UPDATE run_step SET status = 'FAILED', error_message = :message, finished_at = :now
				    WHERE status = 'RUNNING' AND run_id IN (SELECT id FROM overdue)
				)
				SELECT count(*) FROM overdue
				""")
			.param("message", message)
			.param("now", now.atOffset(ZoneOffset.UTC))
			.query(Integer.class)
			.single();
	}

	private static Attempt attempt(ResultSet rs, int rowNum) throws SQLException {
		return new Attempt(rs.getLong("id"), rs.getObject("run_date", LocalDate.class),
				RunMode.valueOf(rs.getString("mode")), rs.getObject("deadline_at", OffsetDateTime.class));
	}

	private static void requireOwned(int rows, Attempt attempt) {
		if (rows == 0) {
			throw new AttemptLostException(attempt);
		}
	}

}
