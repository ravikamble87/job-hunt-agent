package com.jobhuntagent.app.run;

import java.time.Clock;
import java.time.Duration;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.domain.RunStatus;
import org.junit.jupiter.api.BeforeEach;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

// Not @Transactional: the concurrent callers use their own connections and need real commits.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class JdbcRunTriggerContractTest extends RunTriggerContractTest {

	private final JdbcClient jdbcClient;

	@Autowired
	JdbcRunTriggerContractTest(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	@BeforeEach
	void deleteRuns() {
		jdbcClient.sql("DELETE FROM daily_run").update();
	}

	@Override
	protected RunTrigger createTrigger(Clock clock) {
		return new JdbcRunTrigger(jdbcClient, clock, new RunProperties(MAX_DURATION, Duration.ZERO));
	}

	@Override
	protected void finishRun(long runId, RunStatus status) {
		jdbcClient.sql("UPDATE daily_run SET status = :status, finished_at = started_at WHERE id = :id")
			.param("status", status.name())
			.param("id", runId)
			.update();
	}

	@Override
	protected long countRuns() {
		return jdbcClient.sql("SELECT count(*) FROM daily_run").query(Long.class).single();
	}

}
