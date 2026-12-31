package com.jobhuntagent.app.run;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import com.jobhuntagent.app.run.RunRepository.Attempt;
import com.jobhuntagent.app.run.RunRepository.AttemptLostException;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.domain.Phase;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Executes the phases of the daily run in the background. The job portals run beside the two
 * phases on LinkedIn, which come one after the other. Each phase has a time limit, and none
 * can stop another: whatever one could not do, the others still run.
 */
@Service
class DailyRunOrchestrator implements RunStarter {

	private static final Logger log = LoggerFactory.getLogger(DailyRunOrchestrator.class);

	/** For a phase that was told to stop: to close its browser tab and to store its end. */
	private static final Duration GRACE = Duration.ofSeconds(30);

	private final RunTrigger runTrigger;

	private final RunRepository repository;

	private final Clock clock;

	private final Function<Phase, Duration> budgets;

	private final Duration grace;

	private final Map<Phase, PhaseWork> phases = new EnumMap<>(Phase.class);

	/**
	 * Not virtual threads: the interrupt that ends a phase would close the database connection
	 * that a virtual thread is just using.
	 */
	private final Set<Thread> workers = ConcurrentHashMap.newKeySet();

	private final List<Thread> runs = new CopyOnWriteArrayList<>();

	private volatile boolean closing;

	@Autowired
	DailyRunOrchestrator(RunTrigger runTrigger, RunRepository repository, Clock clock, JobHuntSettings settings,
			List<PhaseWork> phases) {
		this(runTrigger, repository, clock,
				phase -> Duration.ofMinutes(settings.phases().minutes().getOrDefault(phase, 0)), GRACE, phases);
	}

	DailyRunOrchestrator(RunTrigger runTrigger, RunRepository repository, Clock clock, Function<Phase, Duration> budgets,
			Duration grace, List<PhaseWork> phases) {
		this.runTrigger = runTrigger;
		this.repository = repository;
		this.clock = clock;
		this.budgets = budgets;
		this.grace = grace;
		for (PhaseWork phase : phases) {
			if (this.phases.put(phase.phase(), phase) != null) {
				throw new IllegalStateException("More than one class is registered for " + phase.phase());
			}
		}
	}

	/** Returns as soon as the run is claimed; the phases continue in the background. */
	RunTriggerResult trigger(TriggerType type) {
		RunTriggerResult result = runTrigger.trigger(type);
		if (result.started()) {
			runs.add(Thread.ofPlatform().name("daily-run").start(() -> {
				execute(result.runId());
				runs.remove(Thread.currentThread());
			}));
		}
		return result;
	}

	@Override
	public boolean startToday() {
		return trigger(TriggerType.MANUAL).started();
	}

	/** Ends the phases that are going on. What they found stays, and a later trigger goes on from there. */
	void stopNow() {
		workers.forEach(Thread::interrupt);
	}

	/**
	 * The app has just started, so a run that is still going on lost its process. Only one app can
	 * run at a time, because the port is taken before this event comes.
	 */
	@EventListener(ApplicationReadyEvent.class)
	void closeUnfinishedRuns() {
		int closed = repository.failUnfinished("The app was closed before the run was done.", clock.instant());
		if (closed > 0) {
			log.warn("Marked {} unfinished run(s) as FAILED", closed);
		}
	}

	@PreDestroy
	void close() throws InterruptedException {
		closing = true;
		stopNow();
		for (Thread run : runs) {
			run.join(Duration.ofSeconds(10));
		}
	}

	private void execute(long runId) {
		Attempt attempt = repository.findAttempt(runId);
		try {
			Set<Phase> done = repository.findSucceeded(runId);
			// New things may have been found since, so this one is never skipped.
			done.remove(Phase.CLOSE_AND_EXPORT);
			List<String> gaps = new CopyOnWriteArrayList<>();
			// Kept free, so that the export also happens when the others use up all of their time.
			Instant end = attempt.deadlineAt().toInstant();
			Instant endOfSearch = end.minus(reserve(attempt));

			Thread portals = start("portals", () -> {
				try {
					phase(attempt, Phase.PORTALS, done, endOfSearch, gaps);
				}
				catch (RuntimeException ex) {
					log.error("The portals ended outside of their phase", ex);
					gaps.add(Phase.PORTALS.title() + ": Something went wrong.");
				}
			});
			// One after the other: LinkedIn must only ever see one slow visitor.
			phase(attempt, Phase.LINKEDIN_POSTS, done, endOfSearch, gaps);
			phase(attempt, Phase.TARGET_COMPANIES, done, endOfSearch, gaps);
			portals.join();
			phase(attempt, Phase.CLOSE_AND_EXPORT, done, end, gaps);

			repository.finishRun(attempt, gaps.isEmpty() ? RunStatus.SUCCEEDED : RunStatus.PARTIAL,
					gaps.isEmpty() ? null : String.join("\n", new ArrayList<>(gaps)), clock.instant());
			log.info("Run {} finished with {} gap(s)", runId, gaps.size());
		}
		catch (AttemptLostException ex) {
			log.warn("Stopped: {}", ex.getMessage());
		}
		catch (InterruptedException | RuntimeException ex) {
			log.error("Run {} failed outside of its phases", runId, ex);
			fail(attempt);
		}
	}

	private Duration reserve(Attempt attempt) {
		Duration half = Duration.between(clock.instant(), attempt.deadlineAt()).dividedBy(2);
		Duration wanted = budgets.apply(Phase.CLOSE_AND_EXPORT);
		return (wanted.compareTo(half) < 0) ? wanted : half;
	}

	private void fail(Attempt attempt) {
		try {
			repository.finishRun(attempt, RunStatus.FAILED, "Something went wrong. The log file of the app has the details.",
					clock.instant());
		}
		catch (RuntimeException ex) {
			log.warn("The end of run {} was not stored; it is closed at the next start", attempt.runId(), ex);
		}
	}

	/** Waits until the phase is over or its time is up. */
	private void phase(Attempt attempt, Phase phase, Set<Phase> done, Instant latest, List<String> gaps) {
		PhaseWork work = phases.get(phase);
		if (work == null || done.contains(phase) || closing) {
			return;
		}
		Instant startedAt = clock.instant();
		Instant budgetEnd = startedAt.plus(budgets.apply(phase));
		Instant deadline = budgetEnd.isBefore(latest) ? budgetEnd : latest;
		repository.startPhase(attempt, phase, startedAt, deadline);
		Execution execution = new Execution(work, new PhaseWork.Context(attempt.runId(), attempt.runDate(), deadline));
		Thread worker = start("phase-" + phase.number(), execution);
		workers.add(worker);
		boolean timeUp = false;
		try {
			// A thread that joins for zero time would wait for ever.
			Duration time = Duration.between(clock.instant(), deadline);
			timeUp = !worker.join(time.isPositive() ? time : Duration.ofMillis(1));
			if (timeUp) {
				worker.interrupt();
				if (!worker.join(grace)) {
					log.warn("{} did not stop in time and is left alone", phase);
				}
			}
		}
		catch (InterruptedException ex) {
			// Nobody interrupts the thread of a run.
			throw new IllegalStateException(ex);
		}
		finally {
			workers.remove(worker);
		}
		finish(attempt, phase, execution, timeUp, gaps);
	}

	private void finish(Attempt attempt, Phase phase, Execution execution, boolean timeUp, List<String> gaps) {
		PhaseWork.Result result = execution.result;
		RunStatus status;
		String message;
		if (result != null) {
			status = result.complete() ? RunStatus.SUCCEEDED : RunStatus.PARTIAL;
			message = result.message();
		}
		else if (execution.error != null && !timeUp) {
			status = RunStatus.FAILED;
			message = "Something went wrong. The log file of the app has the details.";
			log.error("{} failed", phase, execution.error);
		}
		else {
			status = RunStatus.PARTIAL;
			message = timeUp ? "The time was up. What I found is saved." : "It was stopped. What I found is saved.";
		}
		repository.finishPhase(attempt, phase, status, message, clock.instant());
		if (status != RunStatus.SUCCEEDED) {
			gaps.add(phase.title() + ": " + message);
		}
	}

	private static Thread start(String name, Runnable task) {
		return Thread.ofPlatform().name(name).start(task);
	}

	/** Without a result and without an error, the phase was interrupted. */
	private static class Execution implements Runnable {

		private final PhaseWork work;

		private final PhaseWork.Context context;

		private volatile PhaseWork.Result result;

		private volatile RuntimeException error;

		Execution(PhaseWork work, PhaseWork.Context context) {
			this.work = work;
			this.context = context;
		}

		@Override
		public void run() {
			try {
				result = work.run(context);
			}
			catch (InterruptedException ex) {
				// Its time was up, or the user stopped it.
			}
			catch (RuntimeException ex) {
				error = ex;
			}
		}

	}

}
