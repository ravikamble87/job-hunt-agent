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
import com.jobhuntagent.domain.RunEventKind;
import com.jobhuntagent.domain.RunMode;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.TriggerType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Read side of the daily run. */
@Repository
class RunQueries {

	private final JdbcClient jdbcClient;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	RunQueries(JdbcClient jdbcClient, JsonMapper jsonMapper, Clock clock) {
		this.jdbcClient = jdbcClient;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	Optional<RunView> findToday() {
		return jdbcClient.sql("""
				SELECT id, run_date, mode, trigger_type, status, started_at, deadline_at, finished_at, error_message
				FROM daily_run WHERE run_date = :today
				""")
			.param("today", BusinessTime.dateOf(clock.instant()))
			.query((rs, rowNum) -> new RunView(rs.getLong("id"), rs.getObject("run_date", LocalDate.class),
					RunMode.valueOf(rs.getString("mode")), TriggerType.valueOf(rs.getString("trigger_type")),
					RunStatus.valueOf(rs.getString("status")), instant(rs, "started_at"), instant(rs, "deadline_at"),
					instant(rs, "finished_at"), rs.getString("error_message")))
			.optional();
	}

	/** Empty when the run does not exist; an empty list when none of its steps has started. */
	Optional<List<StepView>> findSteps(long runId) {
		if (!exists(runId)) {
			return Optional.empty();
		}
		return Optional.of(jdbcClient.sql("""
				SELECT step_no, name, status, attempt, input_json, output_json, error_message, cost_inr,
				       started_at, finished_at
				FROM run_step WHERE run_id = :runId ORDER BY step_no
				""")
			.param("runId", runId)
			.query((rs, rowNum) -> new StepView(rs.getInt("step_no"), rs.getString("name"),
					RunStatus.valueOf(rs.getString("status")), rs.getInt("attempt"), json(rs, "input_json"),
					json(rs, "output_json"), rs.getString("error_message"), rs.getBigDecimal("cost_inr"),
					instant(rs, "started_at"), instant(rs, "finished_at")))
			.list());
	}

	/** Empty when the run does not exist. Otherwise the events after the given number, in order. */
	Optional<List<RunEventView>> findEvents(long runId, int after) {
		if (!exists(runId)) {
			return Optional.empty();
		}
		return Optional.of(jdbcClient.sql("""
				SELECT seq, step_no, at, kind, message, detail
				FROM run_event WHERE run_id = :runId AND seq > :after ORDER BY seq
				""")
			.param("runId", runId)
			.param("after", after)
			.query((rs, rowNum) -> new RunEventView(rs.getInt("seq"), rs.getObject("step_no", Integer.class),
					instant(rs, "at"), RunEventKind.valueOf(rs.getString("kind")), rs.getString("message"),
					json(rs, "detail")))
			.list());
	}

	boolean exists(long runId) {
		return jdbcClient.sql("SELECT EXISTS (SELECT 1 FROM daily_run WHERE id = :runId)")
			.param("runId", runId)
			.query(Boolean.class)
			.single();
	}

	private JsonNode json(ResultSet rs, String column) throws SQLException {
		String json = rs.getString(column);
		return json == null ? null : jsonMapper.readTree(json);
	}

	private static Instant instant(ResultSet rs, String column) throws SQLException {
		OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
		return value == null ? null : value.toInstant();
	}

}
