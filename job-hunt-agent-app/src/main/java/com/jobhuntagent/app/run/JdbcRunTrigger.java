package com.jobhuntagent.app.run;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import com.jobhuntagent.domain.RunMode;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The lock is the unique constraint on daily_run.run_date. Deliberately not
 * transactional: the insert must commit on its own, so that the SELECT of a caller that
 * lost the race runs on a fresh snapshot and sees the winner's row.
 */
@Component
class JdbcRunTrigger implements RunTrigger {

	private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

	private final JdbcClient jdbcClient;

	private final Clock clock;

	JdbcRunTrigger(JdbcClient jdbcClient, Clock clock) {
		this.jdbcClient = jdbcClient;
		this.clock = clock;
	}

	@Override
	public RunTriggerResult trigger(TriggerType type, RunMode mode) {
		// Read the clock once, so run_date and started_at cannot straddle midnight.
		Instant now = clock.instant();
		LocalDate runDate = LocalDate.ofInstant(now, BUSINESS_ZONE);

		return insertRun(runDate, type, mode, now)
			.map(id -> new RunTriggerResult(id, runDate, RunStatus.RUNNING))
			.orElseGet(() -> new RunTriggerResult(findRunId(runDate), runDate, RunStatus.SKIPPED_ALREADY_RAN));
	}

	/** Returns the new id, or empty if the date is already taken. */
	private Optional<Long> insertRun(LocalDate runDate, TriggerType type, RunMode mode, Instant startedAt) {
		return jdbcClient.sql("""
				INSERT INTO daily_run (run_date, mode, trigger_type, status, started_at)
				VALUES (:runDate, :mode, :triggerType, :status, :startedAt)
				ON CONFLICT (run_date) DO NOTHING
				RETURNING id
				""")
			.param("runDate", runDate)
			.param("mode", mode.name())
			.param("triggerType", type.name())
			.param("status", RunStatus.RUNNING.name())
			// The PostgreSQL driver maps OffsetDateTime to timestamptz, but not Instant.
			.param("startedAt", startedAt.atOffset(ZoneOffset.UTC))
			.query(Long.class)
			.optional();
	}

	private Long findRunId(LocalDate runDate) {
		return jdbcClient.sql("SELECT id FROM daily_run WHERE run_date = :runDate")
			.param("runDate", runDate)
			.query(Long.class)
			.single();
	}

}
