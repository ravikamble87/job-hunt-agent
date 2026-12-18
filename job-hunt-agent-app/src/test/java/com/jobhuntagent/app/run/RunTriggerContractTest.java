package com.jobhuntagent.app.run;

import java.time.Clock;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The behaviour every {@link RunTrigger} must have. A subclass supplies the
 * implementation and starts each test with no runs stored.
 */
abstract class RunTriggerContractTest {

	private static final Instant DAY_ONE = Instant.parse("2026-12-18T03:15:00Z"); // 08:45 IST

	private static final Instant DAY_TWO = Instant.parse("2026-12-19T03:15:00Z");

	/** Creates a trigger that reads the time from the given clock and shares storage with the others. */
	protected abstract RunTrigger createTrigger(Clock clock);

	protected abstract long countRuns();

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
		RunTriggerResult repeat = triggerAt(DAY_ONE.plusSeconds(3600));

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
		int callers = 10;
		RunTrigger trigger = createTrigger(fixedAt(DAY_ONE));
		CountDownLatch ready = new CountDownLatch(callers);
		CountDownLatch go = new CountDownLatch(1);
		List<RunTriggerResult> results = new ArrayList<>();

		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			List<Future<RunTriggerResult>> futures = new ArrayList<>();
			for (int i = 0; i < callers; i++) {
				futures.add(executor.submit(() -> {
					ready.countDown();
					go.await();
					return trigger.trigger(TriggerType.LOGON, RunMode.FULL);
				}));
			}
			boolean allReady = ready.await(10, TimeUnit.SECONDS);
			go.countDown();
			assertThat(allReady).isTrue();
			for (Future<RunTriggerResult> future : futures) {
				results.add(future.get(30, TimeUnit.SECONDS));
			}
		}

		assertThat(results).filteredOn(RunTriggerResult::started).hasSize(1);
		assertThat(results).filteredOn(result -> result.status() == RunStatus.SKIPPED_ALREADY_RAN)
			.hasSize(callers - 1);
		assertThat(results).extracting(RunTriggerResult::runId).doesNotContainNull().containsOnly(results.getFirst().runId());
		assertThat(countRuns()).isEqualTo(1);
	}

	@Test
	void halfPastMidnightInIndiaCountsAsTheIndianDate() {
		// 00:30 IST on the 18th is still 19:00 UTC on the 17th.
		RunTriggerResult result = triggerAt(Instant.parse("2026-12-17T19:00:00Z"));

		assertThat(result.runDate()).isEqualTo(LocalDate.of(2026, 12, 18));
	}

	private RunTriggerResult triggerAt(Instant instant) {
		return createTrigger(fixedAt(instant)).trigger(TriggerType.MANUAL, RunMode.FULL);
	}

	private static Clock fixedAt(Instant instant) {
		return Clock.fixed(instant, ZoneOffset.UTC);
	}

}
