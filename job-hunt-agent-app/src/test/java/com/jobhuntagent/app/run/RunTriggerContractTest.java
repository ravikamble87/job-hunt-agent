package com.jobhuntagent.app.run;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.jobhuntagent.domain.RunMode;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The behaviour every {@link RunTrigger} must have. A subclass supplies the
 * implementation and starts each test with no runs stored.
 */
abstract class RunTriggerContractTest {

	private static final Instant DAY_ONE = Instant.parse("2026-12-18T03:15:00Z"); // 08:45 IST

	private static final Instant DAY_TWO = Instant.parse("2026-12-19T03:15:00Z");

	/** The time limit every trigger under test has to be created with. */
	protected static final Duration MAX_DURATION = Duration.ofMinutes(30);

	private static final int CALLERS = 10;

	/** Creates a trigger that reads the time from the given clock and shares storage with the others. */
	protected abstract RunTrigger createTrigger(Clock clock);

	protected abstract long countRuns();

	/** Ends the stored run with this status, as the orchestrator would. */
	protected abstract void finishRun(long runId, RunStatus status);

	@Test
	void firstCallStartsTheRun() {
		RunTriggerResult result = triggerAt(DAY_ONE);

		assertThat(result.started()).isTrue();
		assertThat(result.status()).isEqualTo(RunStatus.RUNNING);
		assertThat(result.runId()).isNotNull();
		assertThat(result.runDate()).isEqualTo(LocalDate.of(2026, 12, 18));
	}

	@Test
	void sameDayRepeatIsSkippedWithTheSameId() {
		RunTriggerResult first = triggerAt(DAY_ONE);
		RunTriggerResult repeat = triggerAt(DAY_ONE.plusSeconds(60));

		assertThat(repeat.started()).isFalse();
		assertThat(repeat.status()).isEqualTo(RunStatus.SKIPPED_ALREADY_RAN);
		assertThat(repeat.runId()).isEqualTo(first.runId());
		assertThat(repeat.runDate()).isEqualTo(first.runDate());
		assertThat(countRuns()).isEqualTo(1);
	}

	@Test
	void nextDayStartsANewRun() {
		RunTriggerResult first = triggerAt(DAY_ONE);
		RunTriggerResult nextDay = triggerAt(DAY_TWO);

		assertThat(nextDay.started()).isTrue();
		assertThat(nextDay.runId()).isNotEqualTo(first.runId());
		assertThat(nextDay.runDate()).isEqualTo(LocalDate.of(2026, 12, 19));
		assertThat(countRuns()).isEqualTo(2);
	}

	@Test
	void concurrentCallsStartExactlyOneRun() throws Exception {
		List<RunTriggerResult> results = triggerConcurrently(TriggerType.LOGON);

		assertThat(results).filteredOn(RunTriggerResult::started).hasSize(1);
		assertThat(results).filteredOn(result -> result.status() == RunStatus.SKIPPED_ALREADY_RAN)
			.hasSize(CALLERS - 1);
		assertThat(results).extracting(RunTriggerResult::runId).doesNotContainNull().containsOnly(results.getFirst().runId());
		assertThat(countRuns()).isEqualTo(1);
	}

	@Test
	void halfPastMidnightInIndiaCountsAsTheIndianDate() {
		// 00:30 IST on the 18th is still 19:00 UTC on the 17th.
		RunTriggerResult result = triggerAt(Instant.parse("2026-12-17T19:00:00Z"));

		assertThat(result.runDate()).isEqualTo(LocalDate.of(2026, 12, 18));
	}

	@ParameterizedTest
	@EnumSource(names = { "FAILED", "PARTIAL" })
	void manualTriggerResumesAnUnfinishedRun(RunStatus status) {
		RunTriggerResult first = triggerAt(DAY_ONE);
		finishRun(first.runId(), status);

		RunTriggerResult resumed = triggerAt(DAY_ONE.plusSeconds(60));

		assertThat(resumed.started()).isTrue();
		assertThat(resumed.resumed()).isTrue();
		assertThat(resumed.runId()).isEqualTo(first.runId());
		assertThat(countRuns()).isEqualTo(1);
		// It is running again, so the next call has nothing to resume.
		assertThat(triggerAt(DAY_ONE.plusSeconds(61)).started()).isFalse();
	}

	@ParameterizedTest
	@EnumSource(names = { "LOGON", "SCHEDULE" })
	void automaticTriggersNeverResume(TriggerType type) {
		RunTriggerResult first = triggerAt(DAY_ONE);
		finishRun(first.runId(), RunStatus.FAILED);

		RunTriggerResult result = triggerAt(DAY_ONE.plusSeconds(60), type);

		assertThat(result.started()).isFalse();
		assertThat(result.status()).isEqualTo(RunStatus.SKIPPED_ALREADY_RAN);
		assertThat(result.runId()).isEqualTo(first.runId());
	}

	@Test
	void succeededRunIsNotResumed() {
		RunTriggerResult first = triggerAt(DAY_ONE);
		finishRun(first.runId(), RunStatus.SUCCEEDED);

		assertThat(triggerAt(DAY_ONE.plusSeconds(60)).started()).isFalse();
	}

	@Test
	void runStillRunningIsResumedOnlyAfterItsDeadline() {
		RunTriggerResult first = triggerAt(DAY_ONE);

		assertThat(triggerAt(DAY_ONE.plus(MAX_DURATION).minusSeconds(1)).started()).isFalse();
		assertThat(triggerAt(DAY_ONE.plus(MAX_DURATION), TriggerType.LOGON).started()).isFalse();
		RunTriggerResult resumed = triggerAt(DAY_ONE.plus(MAX_DURATION));
		assertThat(resumed.resumed()).isTrue();
		assertThat(resumed.runId()).isEqualTo(first.runId());
		// The resumed run has the full time again.
		assertThat(triggerAt(DAY_ONE.plus(MAX_DURATION).plusSeconds(60)).started()).isFalse();
	}

	@Test
	void failedRunOfAnotherDayIsLeftAlone() {
		RunTriggerResult first = triggerAt(DAY_ONE);
		finishRun(first.runId(), RunStatus.FAILED);

		RunTriggerResult nextDay = triggerAt(DAY_TWO);

		assertThat(nextDay.started()).isTrue();
		assertThat(nextDay.resumed()).isFalse();
		assertThat(nextDay.runId()).isNotEqualTo(first.runId());
	}

	@Test
	void concurrentManualCallsResumeTheRunOnce() throws Exception {
		RunTriggerResult first = triggerAt(DAY_ONE);
		finishRun(first.runId(), RunStatus.FAILED);

		List<RunTriggerResult> results = triggerConcurrently(TriggerType.MANUAL);

		assertThat(results).filteredOn(RunTriggerResult::started)
			.singleElement()
			.satisfies(result -> assertThat(result.resumed()).isTrue());
		assertThat(results).extracting(RunTriggerResult::runId).containsOnly(first.runId());
	}

	private RunTriggerResult triggerAt(Instant instant) {
		return triggerAt(instant, TriggerType.MANUAL);
	}

	private RunTriggerResult triggerAt(Instant instant, TriggerType type) {
		return createTrigger(fixedAt(instant)).trigger(type, RunMode.FULL);
	}

	/** All callers wait for each other, so that they really compete. */
	private List<RunTriggerResult> triggerConcurrently(TriggerType type) throws Exception {
		RunTrigger trigger = createTrigger(fixedAt(DAY_ONE));
		CountDownLatch ready = new CountDownLatch(CALLERS);
		CountDownLatch go = new CountDownLatch(1);
		List<RunTriggerResult> results = new ArrayList<>();

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			List<Future<RunTriggerResult>> futures = new ArrayList<>();
			for (int i = 0; i < CALLERS; i++) {
				futures.add(executor.submit(() -> {
					ready.countDown();
					go.await();
					return trigger.trigger(type, RunMode.FULL);
				}));
			}
			boolean allReady = ready.await(10, TimeUnit.SECONDS);
			go.countDown();
			assertThat(allReady).isTrue();
			for (Future<RunTriggerResult> future : futures) {
				results.add(future.get(30, TimeUnit.SECONDS));
			}
		}
		return results;
	}

	private static Clock fixedAt(Instant instant) {
		return Clock.fixed(instant, ZoneOffset.UTC);
	}

}
