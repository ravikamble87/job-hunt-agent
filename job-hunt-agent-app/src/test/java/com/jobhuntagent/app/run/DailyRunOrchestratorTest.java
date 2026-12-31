package com.jobhuntagent.app.run;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.run.RunView.PhaseView;
import com.jobhuntagent.domain.Phase;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;

// Not @Transactional: the phases run on threads of their own.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class DailyRunOrchestratorTest {

	private static final Phase[] ALL = { Phase.PORTALS, Phase.LINKEDIN_POSTS, Phase.TARGET_COMPANIES,
			Phase.CLOSE_AND_EXPORT };

	private final JdbcClient jdbcClient;

	private final RunRepository repository;

	private final RunQueries queries;

	private final Map<Phase, FakePhase> phases = new EnumMap<>(Phase.class);

	private Duration total = Duration.ofSeconds(20);

	private Duration budget = Duration.ofSeconds(10);

	private DailyRunOrchestrator orchestrator;

	@Autowired
	DailyRunOrchestratorTest(JdbcClient jdbcClient, RunRepository repository, RunQueries queries) {
		this.jdbcClient = jdbcClient;
		this.repository = repository;
		this.queries = queries;
	}

	@BeforeEach
	void clean() {
		jdbcClient.sql("DELETE FROM daily_run").update();
		for (Phase phase : ALL) {
			phases.put(phase, new FakePhase(phase));
		}
	}

	@AfterEach
	void close() throws InterruptedException {
		if (orchestrator != null) {
			orchestrator.close();
		}
		jdbcClient.sql("DELETE FROM daily_run").update();
	}

	@Test
	void allPhasesRunAndTheRunSucceeds() throws Exception {
		RunView run = triggerAndWait();

		assertThat(run.status()).isEqualTo(RunStatus.SUCCEEDED);
		assertThat(run.phases()).extracting(PhaseView::phase).containsExactly(ALL);
		assertThat(run.phases()).extracting(PhaseView::status).containsOnly(RunStatus.SUCCEEDED);
		assertThat(run.phases()).extracting(PhaseView::message).containsOnly("Fine.");
	}

	@Test
	void thePortalsRunBesideLinkedInAndTheTwoLinkedInPhasesNeverTogether() throws Exception {
		CountDownLatch both = new CountDownLatch(2);
		AtomicInteger onLinkedIn = new AtomicInteger();
		AtomicInteger most = new AtomicInteger();
		phases.get(Phase.PORTALS).work = () -> meet(both);
		phases.get(Phase.LINKEDIN_POSTS).work = () -> {
			meet(both);
			most.accumulateAndGet(onLinkedIn.incrementAndGet(), Math::max);
			Thread.sleep(100);
			onLinkedIn.decrementAndGet();
		};
		phases.get(Phase.TARGET_COMPANIES).work = () -> {
			most.accumulateAndGet(onLinkedIn.incrementAndGet(), Math::max);
			Thread.sleep(100);
			onLinkedIn.decrementAndGet();
		};

		assertThat(triggerAndWait().status()).isEqualTo(RunStatus.SUCCEEDED);
		assertThat(most).hasValue(1);
	}

	@Test
	void aBrokenPhaseDoesNotStopTheOthers() throws Exception {
		phases.get(Phase.LINKEDIN_POSTS).work = () -> {
			throw new IllegalStateException("broken");
		};

		RunView run = triggerAndWait();

		assertThat(run.status()).isEqualTo(RunStatus.PARTIAL);
		assertThat(run.errorMessage()).startsWith("LinkedIn hiring posts: Something went wrong.").doesNotContain("broken");
		assertThat(run.phases()).extracting(PhaseView::status)
			.containsExactly(RunStatus.SUCCEEDED, RunStatus.FAILED, RunStatus.SUCCEEDED, RunStatus.SUCCEEDED);
	}

	@Test
	void aPhaseEndsWhenItsTimeIsUpAndTheNextOneStarts() throws Exception {
		budget = Duration.ofMillis(300);
		phases.get(Phase.PORTALS).work = () -> Thread.sleep(60_000);
		phases.get(Phase.LINKEDIN_POSTS).work = () -> Thread.sleep(60_000);
		Instant start = Instant.now();

		RunView run = triggerAndWait();

		assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(5));
		assertThat(run.phases()).extracting(PhaseView::status)
			.containsExactly(RunStatus.PARTIAL, RunStatus.PARTIAL, RunStatus.SUCCEEDED, RunStatus.SUCCEEDED);
		assertThat(run.phases().getFirst().message()).isEqualTo("The time was up. What I found is saved.");
	}

	/** Even a phase that ignores the end of its time cannot hold up the run. */
	@Test
	void theWholeRunEndsInTimeAndStillExports() throws Exception {
		total = Duration.ofSeconds(2);
		phases.get(Phase.PORTALS).work = () -> Thread.sleep(60_000);
		phases.get(Phase.TARGET_COMPANIES).work = () -> {
			Instant end = Instant.now().plusSeconds(8);
			while (Instant.now().isBefore(end)) {
				Thread.onSpinWait();
			}
		};

		RunView run = triggerAndWait();

		assertThat(Duration.between(run.startedAt(), run.finishedAt())).isLessThan(Duration.ofSeconds(3));
		assertThat(run.phases().getLast()).extracting(PhaseView::phase, PhaseView::status)
			.containsExactly(Phase.CLOSE_AND_EXPORT, RunStatus.SUCCEEDED);
	}

	@Test
	void aSecondTriggerRepeatsOnlyWhatIsNotDone() throws Exception {
		phases.get(Phase.TARGET_COMPANIES).result = PhaseWork.Result.incomplete("Please sign in.");
		RunView first = triggerAndWait();
		assertThat(first.errorMessage()).isEqualTo("Target companies: Please sign in.");

		phases.get(Phase.TARGET_COMPANIES).result = PhaseWork.Result.complete("Now it works.");
		RunView second = triggerAndWait();

		assertThat(second.id()).isEqualTo(first.id());
		assertThat(second.status()).isEqualTo(RunStatus.SUCCEEDED);
		assertThat(second.errorMessage()).isNull();
		assertThat(second.phases()).extracting(PhaseView::attempt).containsExactly(1, 1, 2, 2);
		assertThat(phases.get(Phase.PORTALS).runs).hasSize(1);
	}

	@Test
	void theUserCanStopTheRun() throws Exception {
		CountDownLatch started = new CountDownLatch(2);
		for (Phase phase : List.of(Phase.PORTALS, Phase.LINKEDIN_POSTS)) {
			phases.get(phase).work = () -> {
				started.countDown();
				Thread.sleep(60_000);
			};
		}
		trigger();
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
		orchestrator.stopNow();

		RunView run = waitForEnd();
		assertThat(run.phases().getFirst()).extracting(PhaseView::status, PhaseView::message)
			.containsExactly(RunStatus.PARTIAL, "It was stopped. What I found is saved.");
	}

	@Test
	void aRunThatWasCutOffCanBeResumed() throws Exception {
		CountDownLatch started = new CountDownLatch(1);
		phases.get(Phase.PORTALS).work = () -> {
			started.countDown();
			Thread.sleep(60_000);
		};
		RunTriggerResult result = trigger();
		assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

		// The next start of the app.
		orchestrator.closeUnfinishedRuns();

		assertThat(queries.find(result.runId()).orElseThrow()).extracting(RunView::status, RunView::errorMessage)
			.containsExactly(RunStatus.FAILED, "The app was closed before the run was done.");
		orchestrator.close();
		phases.put(Phase.PORTALS, new FakePhase(Phase.PORTALS));
		assertThat(triggerAndWait().status()).isEqualTo(RunStatus.SUCCEEDED);
	}

	@ParameterizedTest
	@CsvSource({ "ck_run_phase_phase, com.jobhuntagent.domain.Phase",
			"ck_run_phase_status, com.jobhuntagent.domain.RunStatus" })
	void valuesInTheDatabaseMatchTheJavaEnums(String constraint, Class<? extends Enum<?>> type) {
		String definition = jdbcClient.sql("SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = :name"
				+ " AND connamespace = current_schema()::regnamespace").param("name", constraint).query(String.class).single();

		assertThat(Pattern.compile("'([^']+)'").matcher(definition).results().map((MatchResult match) -> match.group(1)))
			.containsExactlyInAnyOrderElementsOf(Arrays.stream(type.getEnumConstants()).map(Enum::name).toList());
	}

	private static void meet(CountDownLatch both) throws InterruptedException {
		both.countDown();
		assertThat(both.await(5, TimeUnit.SECONDS)).isTrue();
	}

	private RunView triggerAndWait() throws InterruptedException {
		assertThat(trigger().started()).isTrue();
		return waitForEnd();
	}

	private RunTriggerResult trigger() {
		Clock clock = Clock.systemUTC();
		orchestrator = new DailyRunOrchestrator(new JdbcRunTrigger(jdbcClient, clock, total), repository, clock,
				phase -> budget, Duration.ofMillis(300), List.copyOf(phases.values()));
		return orchestrator.trigger(TriggerType.MANUAL);
	}

	private RunView waitForEnd() throws InterruptedException {
		Instant giveUp = Instant.now().plusSeconds(15);
		while (Instant.now().isBefore(giveUp)) {
			RunView run = queries.findToday().orElseThrow();
			if (run.status() != RunStatus.RUNNING) {
				return run;
			}
			Thread.sleep(20);
		}
		throw new AssertionError("The run did not end");
	}

	private interface Work {

		void run() throws InterruptedException;

	}

	private static class FakePhase implements PhaseWork {

		private final Phase phase;

		private final List<Context> runs = Collections.synchronizedList(new ArrayList<>());

		private Work work = () -> {
		};

		private Result result = Result.complete("Fine.");

		FakePhase(Phase phase) {
			this.phase = phase;
		}

		@Override
		public Phase phase() {
			return phase;
		}

		@Override
		public Result run(Context context) throws InterruptedException {
			runs.add(context);
			work.run();
			return result;
		}

	}

}
