package com.jobhuntagent.app.run;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.Set;

import com.jobhuntagent.domain.Phase;
import com.jobhuntagent.domain.RunStatus;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Writes the progress of a run. Every write checks that the attempt still owns the run, so
 * one that overslept its deadline cannot overwrite the attempt that replaced it.
 */
@Repository
class RunRepository {

	/** One attempt at a run. The deadline is new for every attempt and so identifies it. */
	record Attempt(long runId, LocalDate runDate, OffsetDateTime deadlineAt) {
	}

	/** The run was resumed or closed by someone else; this attempt has to stop. */
	static class AttemptLostException extends RuntimeException {

		AttemptLostException(Attempt attempt) {
			super("Run " + attempt.runId() + " no longer belongs to the attempt with deadline " + attempt.deadlineAt());
		}

	}

	private static final String OWNED = " id = :runId AND status = 'RUNNING' AND deadline_at = :runDeadline ";

	private final JdbcClient jdbcClient;

	private final ApplicationEventPublisher publisher;

	RunRepository(JdbcClient jdbcClient, ApplicationEventPublisher publisher) {
		this.jdbcClient = jdbcClient;
		this.publisher = publisher;
	}

	Attempt findAttempt(long runId) {
		return jdbcClient.sql("SELECT id, run_date, deadline_at FROM daily_run WHERE id = :runId")
			.param("runId", runId)
			.query((rs, rowNum) -> new Attempt(rs.getLong("id"), rs.getObject("run_date", LocalDate.class),
					rs.getObject("deadline_at", OffsetDateTime.class)))
			.single();
	}

	/** A resume does not repeat these. */
	Set<Phase> findSucceeded(long runId) {
		Set<Phase> phases = EnumSet.noneOf(Phase.class);
		jdbcClient.sql("SELECT phase FROM run_phase WHERE run_id = :runId AND status = 'SUCCEEDED'")
			.param("runId", runId)
			.query(String.class)
			.list()
			.forEach(phase -> phases.add(Phase.valueOf(phase)));
		return phases;
	}

	/** A repeated phase reuses its row: the attempt number goes up and the old result goes. */
	void startPhase(Attempt attempt, Phase phase, Instant now, Instant deadline) {
		int rows = jdbcClient.sql("""
				INSERT INTO run_phase AS p (run_id, phase, status, started_at, deadline_at)
				SELECT id, :phase, 'RUNNING', :now, :deadline FROM daily_run WHERE""" + OWNED + """
				ON CONFLICT (run_id, phase) DO UPDATE
				SET status = EXCLUDED.status, started_at = EXCLUDED.started_at, deadline_at = EXCLUDED.deadline_at,
				    attempt = p.attempt + 1, message = NULL, finished_at = NULL
				""")
			.param("runId", attempt.runId())
			.param("runDeadline", attempt.deadlineAt())
			.param("phase", phase.name())
			.param("now", now.atOffset(ZoneOffset.UTC))
			.param("deadline", deadline.atOffset(ZoneOffset.UTC))
			.update();
		requireOwned(rows, attempt);
	}

	void finishPhase(Attempt attempt, Phase phase, RunStatus status, String message, Instant now) {
		int rows = jdbcClient.sql("""
				UPDATE run_phase SET status = :status, message = :message, finished_at = :now
				WHERE phase = :phase AND run_id = (SELECT id FROM daily_run WHERE""" + OWNED + ")")
			.param("runId", attempt.runId())
			.param("runDeadline", attempt.deadlineAt())
			.param("phase", phase.name())
			.param("status", status.name())
			.param("message", message)
			.param("now", now.atOffset(ZoneOffset.UTC))
			.update();
		requireOwned(rows, attempt);
	}

	void finishRun(Attempt attempt, RunStatus status, String message, Instant now) {
		int rows = jdbcClient
			.sql("UPDATE daily_run SET status = :status, error_message = :message, finished_at = :now WHERE" + OWNED)
			.param("runId", attempt.runId())
			.param("runDeadline", attempt.deadlineAt())
			.param("status", status.name())
			.param("message", message)
			.param("now", now.atOffset(ZoneOffset.UTC))
			.update();
		requireOwned(rows, attempt);
	}

	/** Closes the runs and phases of a process that is gone. Returns how many runs. */
	int failUnfinished(String message, Instant now) {
		return jdbcClient.sql("""
				WITH runs AS (
				    UPDATE daily_run SET status = 'FAILED', error_message = :message, finished_at = GREATEST(:now, started_at)
				    WHERE status = 'RUNNING' RETURNING id
				), phases AS (
				    UPDATE run_phase SET status = 'FAILED', message = :message, finished_at = :now WHERE status = 'RUNNING'
				)
				SELECT count(*) FROM runs
				""")
			.param("message", message)
			.param("now", now.atOffset(ZoneOffset.UTC))
			.query(Integer.class)
			.single();
	}

	private void requireOwned(int rows, Attempt attempt) {
		if (rows == 0) {
			throw new AttemptLostException(attempt);
		}
		publisher.publishEvent(Changed.NOW);
	}

}
