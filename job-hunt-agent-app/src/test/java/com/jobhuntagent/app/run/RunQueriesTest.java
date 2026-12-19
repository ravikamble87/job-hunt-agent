package com.jobhuntagent.app.run;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.domain.RunStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

// @Transactional rolls each test back, so no rows are left for other tests.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class RunQueriesTest {

	private static final Instant STARTED = Instant.parse("2026-12-18T03:15:00Z");

	private final JdbcClient jdbcClient;

	private final JsonMapper jsonMapper;

	private long runId;

	@Autowired
	RunQueriesTest(JdbcClient jdbcClient, JsonMapper jsonMapper) {
		this.jdbcClient = jdbcClient;
		this.jsonMapper = jsonMapper;
	}

	@BeforeEach
	void insertRun() {
		jdbcClient.sql("DELETE FROM daily_run").update();
		runId = jdbcClient.sql("""
				INSERT INTO daily_run (run_date, mode, trigger_type, status, started_at, deadline_at)
				VALUES ('2026-12-18', 'FULL', 'MANUAL', 'RUNNING', :started, :started + interval '30 minutes')
				RETURNING id
				""").param("started", STARTED.atOffset(ZoneOffset.UTC)).query(Long.class).single();
	}

	@Test
	void todayIsTheIndianDate() {
		// 19:00 UTC on the 17th is already 00:30 on the 18th in India.
		assertThat(queriesAt("2026-12-17T19:00:00Z").findToday()).hasValueSatisfying(run -> {
			assertThat(run.id()).isEqualTo(runId);
			assertThat(run.runDate()).isEqualTo(LocalDate.of(2026, 12, 18));
			assertThat(run.startedAt()).isEqualTo(STARTED);
			assertThat(run.deadlineAt()).isEqualTo(STARTED.plusSeconds(1800));
			assertThat(run.finishedAt()).isNull();
		});
		assertThat(queriesAt("2026-12-18T18:30:00Z").findToday()).isEmpty();
	}

	@Test
	void stepsComeInOrderWithTheirJson() {
		jdbcClient.sql("""
				INSERT INTO run_step (run_id, step_no, name, status, input_json, output_json, error_message) VALUES
				    (:runId, 2, 'Status check', 'FAILED', '{"mode": "FULL"}', NULL, 'broken'),
				    (:runId, 1, 'Connections', 'SUCCEEDED', '{"mode": "FULL"}', '{"found": 3}', NULL)
				""").param("runId", runId).update();

		assertThat(queriesAt("2026-12-18T04:00:00Z").findSteps(runId)).hasValueSatisfying(steps -> {
			assertThat(steps).extracting(StepView::stepNo).containsExactly(1, 2);
			assertThat(steps.getFirst().output().get("found").asInt()).isEqualTo(3);
			assertThat(steps.getLast().status()).isEqualTo(RunStatus.FAILED);
			assertThat(steps.getLast().output()).isNull();
			assertThat(steps.getLast().errorMessage()).isEqualTo("broken");
		});
	}

	@Test
	void runWithoutStepsDiffersFromAnUnknownRun() {
		RunQueries queries = queriesAt("2026-12-18T04:00:00Z");

		assertThat(queries.findSteps(runId)).hasValueSatisfying(steps -> assertThat(steps).isEmpty());
		assertThat(queries.findSteps(-1)).isEmpty();
	}

	private RunQueries queriesAt(String instant) {
		return new RunQueries(jdbcClient, jsonMapper, Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
	}

}
