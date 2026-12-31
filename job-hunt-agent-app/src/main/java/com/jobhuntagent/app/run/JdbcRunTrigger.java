package com.jobhuntagent.app.run;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The lock is the unique constraint on daily_run.run_date. Deliberately not
 * transactional: the insert must commit on its own, so that the SELECT of a caller that
 * lost the race runs on a fresh snapshot and sees the winner's row.
 */
@Component
class JdbcRunTrigger implements RunTrigger {

	private final JdbcClient jdbcClient;

	private final Clock clock;

	/** For one attempt; a resume gets the full time again. */
	private final Duration timeLimit;

	@Autowired
	JdbcRunTrigger(JdbcClient jdbcClient, Clock clock, JobHuntSettings settings) {
		this(jdbcClient, clock, Duration.ofMinutes(settings.run().totalTimeBudgetMinutes()));
	}

	JdbcRunTrigger(JdbcClient jdbcClient, Clock clock, Duration timeLimit) {
		this.jdbcClient = jdbcClient;
		this.clock = clock;
		this.timeLimit = timeLimit;
	}

	@Override
	public RunTriggerResult trigger(TriggerType type) {
		// Read the clock once, so run_date and started_at cannot straddle midnight.
		Instant now = clock.instant();
		LocalDate runDate = BusinessTime.dateOf(now);

		Optional<Long> inserted = insertRun(runDate, type, now);
		if (inserted.isPresent()) {
			return new RunTriggerResult(inserted.get(), runDate, RunStatus.RUNNING, false);
		}
		Optional<Long> resumed = type == TriggerType.MANUAL ? resumeRun(runDate, now) : Optional.empty();
		if (resumed.isPresent()) {
			return new RunTriggerResult(resumed.get(), runDate, RunStatus.RUNNING, true);
		}
		return new RunTriggerResult(findRunId(runDate), runDate, RunStatus.SKIPPED_ALREADY_RAN, false);
	}

	/** Returns the new id, or empty if the date is already taken. */
	private Optional<Long> insertRun(LocalDate runDate, TriggerType type, Instant startedAt) {
		return jdbcClient.sql("""
				INSERT INTO daily_run (run_date, trigger_type, status, started_at, deadline_at)
				VALUES (:runDate, :triggerType, :status, :startedAt, :deadlineAt)
				ON CONFLICT (run_date) DO NOTHING
				RETURNING id
				""")
			.param("runDate", runDate)
			.param("triggerType", type.name())
			.param("status", RunStatus.RUNNING.name())
			// The PostgreSQL driver maps OffsetDateTime to timestamptz, but not Instant.
			.param("startedAt", startedAt.atOffset(ZoneOffset.UTC))
			.param("deadlineAt", deadline(startedAt))
			.query(Long.class)
			.optional();
	}

	/**
	 * Returns the id, or empty if the run is not resumable. Of several concurrent callers only
	 * one matches: the others wait for its row lock and then see the new status and deadline.
	 */
	private Optional<Long> resumeRun(LocalDate runDate, Instant now) {
		return jdbcClient.sql("""
				UPDATE daily_run
				SET status = 'RUNNING', deadline_at = :deadlineAt, finished_at = NULL, error_message = NULL
				WHERE run_date = :runDate
				  AND (status IN ('FAILED', 'PARTIAL') OR (status = 'RUNNING' AND deadline_at <= :now))
				RETURNING id
				""")
			.param("runDate", runDate)
			.param("now", now.atOffset(ZoneOffset.UTC))
			.param("deadlineAt", deadline(now))
			.query(Long.class)
			.optional();
	}

	private OffsetDateTime deadline(Instant from) {
		return from.plus(timeLimit).atOffset(ZoneOffset.UTC);
	}

	private Long findRunId(LocalDate runDate) {
		return jdbcClient.sql("SELECT id FROM daily_run WHERE run_date = :runDate")
			.param("runDate", runDate)
			.query(Long.class)
			.single();
	}

}
