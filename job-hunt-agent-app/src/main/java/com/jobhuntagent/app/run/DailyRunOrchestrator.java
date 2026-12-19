package com.jobhuntagent.app.run;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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

	private final RunTrigger runTrigger;

	private final RunRepository repository;

	private final RunProperties properties;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	/** Sorted by the order of the enum, which is the order of execution. */
	private final Map<DailyStep, Step> steps = new EnumMap<>(DailyStep.class);

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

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
			executor.execute(() -> execute(result.runId()));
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

	/** Interrupts a running step and leaves it a moment to record why the run ended. */
	@PreDestroy
	void stop() throws InterruptedException {
		stopping = true;
		executor.shutdownNow();
		if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
			log.warn("A step did not stop in time");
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
		Future<StepResult> future = executor.submit(() -> step.execute(context));
		try {
			return future.get(remaining.toMillis(), TimeUnit.MILLISECONDS);
		}
		catch (TimeoutException ex) {
			throw new TimeoutException(timeLimitMessage());
		}
		catch (ExecutionException ex) {
			// On shutdown the step is interrupted as well; its own error would hide the cause.
			if (stopping) {
				throw new IllegalStateException("the application was stopped", ex.getCause());
			}
			throw ex.getCause() instanceof Exception cause ? cause : ex;
		}
		catch (InterruptedException ex) {
			// Not interrupted again on purpose: the failure still has to be written to the database.
			throw new IllegalStateException("the application was stopped", ex);
		}
		finally {
			// No effect on a finished step; otherwise interrupts it. Its late result is ignored.
			future.cancel(true);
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
