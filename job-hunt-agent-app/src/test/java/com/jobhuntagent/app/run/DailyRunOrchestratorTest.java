package com.jobhuntagent.app.run;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.domain.DailyStep;
import com.jobhuntagent.domain.RunMode;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

// Not @Transactional: the steps run on other threads and need to see committed rows.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class DailyRunOrchestratorTest {

	private static final Duration LONG = Duration.ofMinutes(30);

	private final JdbcClient jdbcClient;

	private final RunRepository repository;

	private final JsonMapper jsonMapper;

	private final List<Step> registeredSteps;

	private final List<DailyRunOrchestrator> orchestrators = new ArrayList<>();

	/** Names of the steps in the order they were executed, over all attempts. */
	private final List<DailyStep> executed = new CopyOnWriteArrayList<>();

	@Autowired
	DailyRunOrchestratorTest(JdbcClient jdbcClient, RunRepository repository, JsonMapper jsonMapper,
			List<Step> registeredSteps) {
		this.jdbcClient = jdbcClient;
		this.repository = repository;
		this.jsonMapper = jsonMapper;
		this.registeredSteps = registeredSteps;
	}

	@BeforeEach
	void deleteRuns() {
		jdbcClient.sql("DELETE FROM daily_run").update();
	}

	@AfterEach
	void stopOrchestrators() throws InterruptedException {
		for (DailyRunOrchestrator orchestrator : orchestrators) {
			orchestrator.stop();
		}
		deleteRuns();
	}

	@Test
	void registeredPlaceholdersCoverAllEightStepsInOrder() {
		RunTriggerResult result = orchestrator(LONG, registeredSteps.toArray(Step[]::new)).trigger(TriggerType.MANUAL,
				RunMode.FULL);

		assertThat(awaitFinished(result)).containsEntry("status", "SUCCEEDED").containsEntry("error_message", null);
		assertThat(steps(result)).extracting("step_no", "name", "status", "attempt")
			.containsExactly(Arrays.stream(DailyStep.values())
				.map(step -> tuple(step.number(), step.title(), "SUCCEEDED", 1))
				.toArray(Tuple[]::new));
		assertThat(steps(result)).allSatisfy(step -> {
			assertThat(step.get("finished_at")).isNotNull();
			assertThat(step.get("output").toString()).contains("placeholder");
			assertThat(step.get("input").toString()).contains("\"mode\": \"FULL\"");
		});
	}

	@Test
	void activeOnlyLeavesOutSteps4To6() {
		RunTriggerResult result = orchestrator(LONG, registeredSteps.toArray(Step[]::new)).trigger(TriggerType.MANUAL,
				RunMode.ACTIVE_ONLY);

		assertThat(awaitFinished(result)).containsEntry("status", "SUCCEEDED");
		assertThat(steps(result)).extracting("step_no").containsExactly(1, 2, 3, 7, 8);
	}

	@Test
	void failedStepStopsTheRunAndGivesTheReason() {
		RunTriggerResult result = orchestrator(LONG, ok(DailyStep.CONNECTIONS),
				step(DailyStep.STATUS_CHECK, () -> {
					throw new IOException("Gmail said no");
				}), ok(DailyStep.ACTIVE_PROCESSES))
			.trigger(TriggerType.MANUAL, RunMode.FULL);

		assertThat(awaitFinished(result)).containsEntry("status", "FAILED")
			.containsEntry("error_message", "Step 2 (Status check) failed: Gmail said no");
		assertThat(steps(result)).extracting("step_no", "status", "error_message")
			.containsExactly(tuple(1, "SUCCEEDED", null), tuple(2, "FAILED", "Gmail said no"));
		assertThat(executed).doesNotContain(DailyStep.ACTIVE_PROCESSES);
	}

	@Test
	void gapLetsTheRunContinueButEndsItAsPartial() {
		RunTriggerResult result = orchestrator(LONG,
				step(DailyStep.CONNECTIONS, () -> StepResult.withGap(Map.of(), "LinkedIn is not reachable")),
				ok(DailyStep.STATUS_CHECK))
			.trigger(TriggerType.MANUAL, RunMode.FULL);

		assertThat(awaitFinished(result)).containsEntry("status", "PARTIAL")
			.containsEntry("error_message", "Step 1 (Connections): LinkedIn is not reachable");
		assertThat(steps(result)).extracting("step_no", "status")
			.containsExactly(tuple(1, "PARTIAL"), tuple(2, "SUCCEEDED"));
	}

	@Test
	void resumeRepeatsOnlyTheUnfinishedStepsAndKeepsEarlierOutputs() {
		Step first = step(DailyStep.CONNECTIONS, () -> StepResult.complete(Map.of("source", "Gmail")));
		RunTriggerResult failed = orchestrator(LONG, first, step(DailyStep.STATUS_CHECK, () -> {
			throw new IllegalStateException("broken");
		}), ok(DailyStep.ACTIVE_PROCESSES)).trigger(TriggerType.MANUAL, RunMode.FULL);
		awaitFinished(failed);
		executed.clear();

		Step repaired = new TestStep(DailyStep.STATUS_CHECK, context -> StepResult
			.complete(context.output(DailyStep.CONNECTIONS, Map.class).orElseThrow()));
		RunTriggerResult resumed = orchestrator(LONG, first, repaired, ok(DailyStep.ACTIVE_PROCESSES))
			.trigger(TriggerType.MANUAL, RunMode.FULL);

		assertThat(resumed.resumed()).isTrue();
		assertThat(awaitFinished(resumed)).containsEntry("status", "SUCCEEDED").containsEntry("error_message", null);
		assertThat(executed).containsExactly(DailyStep.STATUS_CHECK, DailyStep.ACTIVE_PROCESSES);
		assertThat(steps(resumed)).extracting("step_no", "status", "attempt", "error_message")
			.containsExactly(tuple(1, "SUCCEEDED", 1, null), tuple(2, "SUCCEEDED", 2, null),
					tuple(3, "SUCCEEDED", 1, null));
		assertThat(steps(resumed).get(1).get("output").toString()).contains("Gmail");
	}

	@Test
	void runOverItsTimeLimitIsStoppedAndFails() throws Exception {
		CountDownLatch interrupted = new CountDownLatch(1);
		RunTriggerResult result = orchestrator(Duration.ofMillis(500), step(DailyStep.CONNECTIONS, () -> {
			try {
				Thread.sleep(LONG);
			}
			catch (InterruptedException ex) {
				interrupted.countDown();
			}
			return StepResult.complete(Map.of("late", true));
		}), ok(DailyStep.STATUS_CHECK)).trigger(TriggerType.MANUAL, RunMode.FULL);

		assertThat(awaitFinished(result)).containsEntry("status", "FAILED")
			.containsEntry("error_message", "Step 1 (Connections) failed: the run exceeded its time limit of 500 ms");
		assertThat(interrupted.await(5, TimeUnit.SECONDS)).isTrue();
		assertThat(steps(result)).singleElement().satisfies(step -> {
			assertThat(step).containsEntry("status", "FAILED");
			assertThat(step.get("output")).isNull();
		});
	}

	// Repeated, because the order in which the threads notice the stop varies.
	@RepeatedTest(30)
	void stoppingTheApplicationFailsTheRun() throws Exception {
		CountDownLatch started = new CountDownLatch(1);
		DailyRunOrchestrator orchestrator = orchestrator(LONG, step(DailyStep.CONNECTIONS, () -> {
			started.countDown();
			Thread.sleep(LONG);
			return StepResult.complete(null);
		}));
		RunTriggerResult result = orchestrator.trigger(TriggerType.MANUAL, RunMode.FULL);
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

		orchestrator.stop();

		assertThat(run(result)).containsEntry("status", "FAILED")
			.containsEntry("error_message", "Step 1 (Connections) failed: the application was stopped");
	}

	@Test
	void stoppingDoesNotWaitForAStepThatIgnoresTheInterrupt() throws Exception {
		CountDownLatch started = new CountDownLatch(1);
		AtomicBoolean release = new AtomicBoolean();
		DailyRunOrchestrator orchestrator = orchestrator(LONG, step(DailyStep.CONNECTIONS, () -> {
			started.countDown();
			while (!release.get()) {
				LockSupport.parkNanos(1_000_000);
			}
			return StepResult.complete(null);
		}));
		RunTriggerResult result = orchestrator.trigger(TriggerType.MANUAL, RunMode.FULL);
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

		try {
			orchestrator.stop();

			assertThat(run(result)).containsEntry("status", "FAILED")
				.containsEntry("error_message", "Step 1 (Connections) failed: the application was stopped");
		}
		finally {
			release.set(true);
		}
	}

	@Test
	void attemptThatLostItsRunWritesNothingMore() throws Exception {
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch proceed = new CountDownLatch(1);
		DailyRunOrchestrator orchestrator = orchestrator(LONG, step(DailyStep.CONNECTIONS, () -> {
			started.countDown();
			proceed.await();
			return StepResult.complete(null);
		}), ok(DailyStep.STATUS_CHECK));
		RunTriggerResult result = orchestrator.trigger(TriggerType.MANUAL, RunMode.FULL);
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

		// Another attempt takes the run over, which shows as a new deadline.
		jdbcClient.sql("UPDATE daily_run SET deadline_at = deadline_at + interval '1 minute'").update();
		proceed.countDown();
		orchestrator.stop();

		assertThat(run(result)).containsEntry("status", "RUNNING");
		assertThat(steps(result)).extracting("step_no", "status").containsExactly(tuple(1, "RUNNING"));
		assertThat(executed).containsExactly(DailyStep.CONNECTIONS);
	}

	@Test
	void overdueRunsAreClosedAtStartup() {
		jdbcClient.sql("""
				INSERT INTO daily_run (run_date, mode, trigger_type, status, started_at, deadline_at)
				VALUES ('2026-12-01', 'FULL', 'MANUAL', 'RUNNING', now() - interval '2 hours', now() - interval '1 hour'),
				       ('2026-12-02', 'FULL', 'MANUAL', 'RUNNING', now(), now() + interval '30 minutes')
				""").update();

		orchestrator(LONG).closeOverdueRuns();

		assertThat(jdbcClient.sql("SELECT status FROM daily_run ORDER BY run_date").query(String.class).list())
			.containsExactly("FAILED", "RUNNING");
	}

	@Test
	void sameStepTwiceIsRejected() {
		assertThatIllegalStateException()
			.isThrownBy(() -> orchestrator(LONG, ok(DailyStep.CONTACTS), ok(DailyStep.CONTACTS)))
			.withMessageContaining("CONTACTS");
	}

	private DailyRunOrchestrator orchestrator(Duration maxDuration, Step... steps) {
		RunProperties properties = new RunProperties(maxDuration);
		Clock clock = Clock.systemUTC();
		DailyRunOrchestrator orchestrator = new DailyRunOrchestrator(
				new JdbcRunTrigger(jdbcClient, clock, properties), repository, properties, jsonMapper, clock,
				List.of(steps));
		orchestrators.add(orchestrator);
		return orchestrator;
	}

	private Step ok(DailyStep definition) {
		return step(definition, () -> StepResult.complete(Map.of()));
	}

	private Step step(DailyStep definition, Callable<StepResult> work) {
		return new TestStep(definition, context -> work.call());
	}

	private Map<String, Object> awaitFinished(RunTriggerResult result) {
		await().atMost(Duration.ofSeconds(10)).until(() -> !run(result).get("status").equals(RunStatus.RUNNING.name()));
		return run(result);
	}

	private Map<String, Object> run(RunTriggerResult result) {
		return jdbcClient.sql("SELECT status, error_message FROM daily_run WHERE id = :id")
			.param("id", result.runId())
			.query()
			.singleRow();
	}

	private List<Map<String, Object>> steps(RunTriggerResult result) {
		return jdbcClient.sql("""
				SELECT step_no::int, name, status, attempt::int, error_message, finished_at,
				       input_json::text AS input, output_json::text AS output
				FROM run_step WHERE run_id = :id ORDER BY step_no
				""").param("id", result.runId()).query().listOfRows();
	}

	private interface Work {

		StepResult run(StepContext context) throws Exception;

	}

	/** Records that it was executed, then does the given work. */
	private class TestStep implements Step {

		private final DailyStep definition;

		private final Work work;

		TestStep(DailyStep definition, Work work) {
			this.definition = definition;
			this.work = work;
		}

		@Override
		public DailyStep definition() {
			return definition;
		}

		@Override
		public StepResult execute(StepContext context) throws Exception {
			executed.add(definition);
			return work.run(context);
		}

	}

}
