package com.jobhuntagent.app.run;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.jobhuntagent.app.run.RunRepository.Attempt;
import com.jobhuntagent.app.run.RunRepository.AttemptLostException;
import com.jobhuntagent.domain.DailyStep;
import com.jobhuntagent.domain.RunMode;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Executes the steps of the daily run in order, in the background. The first step that
 * fails stops the run, and so does the deadline.
 */
@Service
class DailyRunOrchestrator {

	private static final Logger log = LoggerFactory.getLogger(DailyRunOrchestrator.class);

	private static final String STOPPED = "the application was stopped";

	private final RunTrigger runTrigger;

	private final RunRepository repository;

	private final RunProperties properties;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	/** Sorted by the order of the enum, which is the order of execution. */
	private final Map<DailyStep, Step> steps = new EnumMap<>(DailyStep.class);

	/** Threads that run the loop and write to the database; these are never interrupted. */
	private final ExecutorService runExecutor = Executors.newVirtualThreadPerTaskExecutor();

	/** Threads that do the work of a step; a timeout or shutdown interrupts these. */
	private final ExecutorService stepExecutor = Executors.newVirtualThreadPerTaskExecutor();

	private final Set<Future<?>> activeSteps = ConcurrentHashMap.newKeySet();

	private volatile boolean stopping;

	DailyRunOrchestrator(RunTrigger runTrigger, RunRepository repository, RunProperties properties,
			JsonMapper jsonMapper, Clock clock, List<Step> steps) {
		this.runTrigger = runTrigger;
		this.repository = repository;
		this.properties = properties;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
		for (Step step : steps) {
			if (this.steps.put(step.definition(), step) != null) {
				throw new IllegalStateException("More than one step is registered for " + step.definition());
			}
		}
	}

	/** Returns as soon as the run is claimed; the steps continue in the background. */
	RunTriggerResult trigger(TriggerType type, RunMode mode) {
		RunTriggerResult result = runTrigger.trigger(type, mode);
		if (result.started()) {
			runExecutor.execute(() -> execute(result.runId()));
		}
		return result;
	}

	@EventListener(ApplicationReadyEvent.class)
	void closeOverdueRuns() {
		int closed = repository.failOverdueRuns("The application stopped before the run finished", clock.instant());
		if (closed > 0) {
			log.warn("Marked {} unfinished run(s) as FAILED", closed);
		}
	}

	/**
	 * Interrupts the running step, then waits until the reason is recorded. The run thread must
	 * not be interrupted: on a virtual thread that closes the database socket it is writing to.
	 */
	@PreDestroy
	void stop() throws InterruptedException {
		stopping = true;
		stepExecutor.shutdownNow();
		// Also ends the wait for a step that ignores the interrupt.
		activeSteps.forEach(step -> step.cancel(true));
		runExecutor.shutdown();
		if (!runExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
			log.warn("The run did not end in time; it is closed at a later start, after its deadline");
		}
	}

	private void execute(long runId) {
		Attempt attempt = repository.findAttempt(runId);
		try {
			List<String> gaps = executeSteps(attempt);
			RunStatus status = gaps.isEmpty() ? RunStatus.SUCCEEDED : RunStatus.PARTIAL;
			finish(attempt, status, gaps.isEmpty() ? null : String.join("\n", gaps));
		}
		catch (StepFailedException ex) {
			log.error("Run {} failed", runId, ex);
			finish(attempt, RunStatus.FAILED, ex.getMessage());
		}
		catch (AttemptLostException ex) {
			log.warn("Stopped: {}", ex.getMessage());
		}
		catch (RuntimeException ex) {
			log.error("Run {} failed outside of a step", runId, ex);
			finish(attempt, RunStatus.FAILED, "Internal error: " + reason(ex));
		}
	}

	/** Returns the gaps the steps reported. */
	private List<String> executeSteps(Attempt attempt) {
		Map<Integer, String> outputs = repository.findSucceededOutputs(attempt.runId());
		List<String> gaps = new ArrayList<>();
		for (Step step : steps.values()) {
			DailyStep definition = step.definition();
			if (!definition.runsIn(attempt.mode()) || outputs.containsKey(definition.number())) {
				continue;
			}
			StepContext context = new StepContext(attempt.runId(), attempt.runDate(), attempt.mode(), outputs,
					jsonMapper);
			repository.startStep(attempt, definition, inputJson(step, context), clock.instant());
			String output;
			StepResult result;
			try {
				result = executeWithinDeadline(step, context, attempt);
				output = jsonMapper.writeValueAsString(result.output());
			}
			catch (Exception ex) {
				String reason = reason(ex);
				repository.finishStep(attempt, definition, RunStatus.FAILED, null, reason, clock.instant());
				throw new StepFailedException(label(definition) + " failed: " + reason, ex);
			}
			RunStatus status = result.gap() == null ? RunStatus.SUCCEEDED : RunStatus.PARTIAL;
			repository.finishStep(attempt, definition, status, output, result.gap(), clock.instant());
			outputs.put(definition.number(), output);
			if (result.gap() != null) {
				gaps.add(label(definition) + ": " + result.gap());
			}
		}
		return gaps;
	}

	private String inputJson(Step step, StepContext context) {
		try {
			return jsonMapper.writeValueAsString(step.input(context));
		}
		catch (RuntimeException ex) {
			throw new StepFailedException(label(step.definition()) + " failed: " + reason(ex), ex);
		}
	}

	/** The step gets its own thread, because only another thread can stop waiting for it. */
	private StepResult executeWithinDeadline(Step step, StepContext context, Attempt attempt) throws Exception {
		Duration remaining = Duration.between(clock.instant(), attempt.deadlineAt());
		if (!remaining.isPositive()) {
			throw new TimeoutException(timeLimitMessage());
		}
		Future<StepResult> future = null;
		try {
			future = stepExecutor.submit(() -> step.execute(context));
			activeSteps.add(future);
			// stop() may have gone through the set just before this step was added to it.
			if (stopping) {
				future.cancel(true);
			}
			return future.get(remaining.toMillis(), TimeUnit.MILLISECONDS);
		}
		catch (TimeoutException ex) {
			throw new TimeoutException(timeLimitMessage());
		}
		// Only stop() rejects or cancels steps.
		catch (RejectedExecutionException | CancellationException ex) {
			throw new IllegalStateException(STOPPED, ex);
		}
		catch (ExecutionException ex) {
			// The step may report the interrupt as an error of its own, which would hide the cause.
			if (stopping) {
				throw new IllegalStateException(STOPPED, ex.getCause());
			}
			throw ex.getCause() instanceof Exception cause ? cause : ex;
		}
		finally {
			if (future != null) {
				// No effect on a finished step; otherwise interrupts it. Its late result is ignored.
				future.cancel(true);
				activeSteps.remove(future);
			}
		}
	}

	private void finish(Attempt attempt, RunStatus status, String message) {
		try {
			repository.finishRun(attempt, status, message, clock.instant());
			log.info("Run {} finished as {}", attempt.runId(), status);
		}
		catch (AttemptLostException ex) {
			log.warn("Stopped: {}", ex.getMessage());
		}
	}

	private String timeLimitMessage() {
		Duration limit = properties.maxDuration();
		return "the run exceeded its time limit of "
				+ (limit.toMinutes() > 0 ? limit.toMinutes() + " minutes" : limit.toMillis() + " ms");
	}

	private static String label(DailyStep step) {
		return "Step " + step.number() + " (" + step.title() + ")";
	}

	private static String reason(Throwable error) {
		return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
	}

	private static class StepFailedException extends RuntimeException {

		StepFailedException(String message, Throwable cause) {
			super(message, cause);
		}

	}

}
