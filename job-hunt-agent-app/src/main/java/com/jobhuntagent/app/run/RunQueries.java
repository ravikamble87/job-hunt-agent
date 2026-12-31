package com.jobhuntagent.app.run;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.run.RunView.PhaseView;
import com.jobhuntagent.domain.Phase;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.TriggerType;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Read side of the daily run. */
@Repository
class RunQueries {

	/** A run in the list of all runs. */
	record RunSummary(long id, LocalDate runDate, RunStatus status, Instant startedAt, Instant finishedAt,
			String errorMessage) {
	}

	private final JdbcClient jdbcClient;

	private final AgentRuns agentRuns;

	private final Clock clock;

	RunQueries(JdbcClient jdbcClient, AgentRuns agentRuns, Clock clock) {
		this.jdbcClient = jdbcClient;
		this.agentRuns = agentRuns;
		this.clock = clock;
	}

	Optional<RunView> findToday() {
		return jdbcClient.sql("SELECT id FROM daily_run WHERE run_date = :today")
			.param("today", BusinessTime.dateOf(clock.instant()))
			.query(Long.class)
			.optional()
			.flatMap(this::find);
	}

	Optional<RunView> find(long runId) {
		return jdbcClient.sql("SELECT * FROM daily_run WHERE id = :id")
			.param("id", runId)
			.query((rs, rowNum) -> new RunView(rs.getLong("id"), rs.getObject("run_date", LocalDate.class),
					TriggerType.valueOf(rs.getString("trigger_type")), RunStatus.valueOf(rs.getString("status")),
					instant(rs, "started_at"), instant(rs, "deadline_at"), instant(rs, "finished_at"),
					rs.getString("error_message"), findPhases(runId), agentRuns.findOfRun(runId)))
			.optional();
	}

	/** The latest first. */
	List<RunSummary> findLatest(int limit) {
		return jdbcClient.sql("""
				SELECT id, run_date, status, started_at, finished_at, error_message FROM daily_run
				ORDER BY run_date DESC LIMIT :limit
				""").param("limit", limit).query(RunSummary.class).list();
	}

	private List<PhaseView> findPhases(long runId) {
		return jdbcClient.sql("SELECT * FROM run_phase WHERE run_id = :id")
			.param("id", runId)
			.query((rs, rowNum) -> new PhaseView(Phase.valueOf(rs.getString("phase")),
					RunStatus.valueOf(rs.getString("status")), rs.getString("message"), rs.getInt("attempt"),
					instant(rs, "started_at"), instant(rs, "deadline_at"), instant(rs, "finished_at")))
			.list()
			.stream()
			.sorted((a, b) -> a.phase().compareTo(b.phase()))
			.toList();
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
		return value == null ? null : value.toInstant();
	}

}
