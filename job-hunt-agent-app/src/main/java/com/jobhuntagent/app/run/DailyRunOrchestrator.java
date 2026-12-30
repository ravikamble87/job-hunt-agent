package com.jobhuntagent.app.run;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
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
import java.util.function.Predicate;

import com.jobhuntagent.app.run.RunRepository.Attempt;
import com.jobhuntagent.app.run.RunRepository.AttemptLostException;
import com.jobhuntagent.domain.DailyStep;
import com.jobhuntagent.domain.RunEventKind;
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
import org.springframework.transaction.support.TransactionOperations;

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

	private final RunEventJournal journal;

	/** Stores a change of status and its event together, or neither. */
	private final TransactionOperations transaction;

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

	DailyRunOrchestrator(RunTrigger runTrigger, RunRepository repository, RunEventJournal journal,
			TransactionOperations transaction, RunProperties properties, JsonMapper jsonMapper, Clock clock,
			List<Step> steps) {
		this.runTrigger = runTrigger;
		this.repository = repository;
		this.journal = journal;
		this.transaction = transaction;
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
			runExecutor.execute(() -> execute(result.runId(), result.resumed()));
		}
		return result;
	}

	@EventListener(ApplicationReadyEvent.class)
	void closeOverdueRuns() {
		String reason = "The application stopped before the run finished";
		Instant now = clock.instant();
		int closed = transaction.execute(status -> {
			for (Attempt attempt : repository.findOverdueAttempts(now)) {
				journal.append(attempt, null, RunEventKind.PROBLEM, reason + ".", null);
				appendRunFinished(attempt, RunStatus.FAILED, reason);
			}
			return repository.failOverdueRuns(reason, now);
		});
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

	private void execute(long runId, boolean resumed) {
		Attempt attempt = repository.findAttempt(runId);
		try {
			List<String> gaps = executeSteps(attempt, resumed);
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
			String reason = "Internal error: " + reason(ex);
			appendProblem(attempt, null, "Something went wrong. " + reason);
			finish(attempt, RunStatus.FAILED, reason);
		}
	}

	/** Returns the gaps the steps reported. */
	private List<String> executeSteps(Attempt attempt, boolean resumed) {
		Map<Integer, String> outputs = repository.findSucceededOutputs(attempt.runId());
		List<String> gaps = new ArrayList<>();
		appendRunStarted(attempt, resumed);
		for (Step step : steps.values()) {
			DailyStep definition = step.definition();
			if (!definition.runsIn(attempt.mode()) || outputs.containsKey(definition.number())) {
				continue;
			}
			StepContext context = new StepContext(attempt.runId(), attempt.runDate(), attempt.mode(), definition,
					outputs, jsonMapper, new StepEvents(journal, attempt, definition));
			Instant startedAt = clock.instant();
			startStep(attempt, definition, inputJson(step, context, attempt), startedAt);
			String output;
			StepResult result;
			try {
				result = executeWithinDeadline(step, context, attempt);
				output = jsonMapper.writeValueAsString(result.output());
			}
			catch (Exception ex) {
				String reason = reason(ex);
				finishStep(attempt, definition, RunStatus.FAILED, null, reason, startedAt);
				throw new StepFailedException(label(definition) + " failed: " + reason, ex);
			}
			RunStatus status = result.gap() == null ? RunStatus.SUCCEEDED : RunStatus.PARTIAL;
			finishStep(attempt, definition, status, output, result.gap(), startedAt);
			outputs.put(definition.number(), output);
			if (result.gap() != null) {
				gaps.add(label(definition) + ": " + result.gap());
			}
		}
		return gaps;
	}

	private String inputJson(Step step, StepContext context, Attempt attempt) {
		try {
			return jsonMapper.writeValueAsString(step.input(context));
		}
		catch (RuntimeException ex) {
			appendProblem(attempt, step.definition(), problem(step.definition(), reason(ex)));
			throw new StepFailedException(label(step.definition()) + " failed: " + reason(ex), ex);
		}
	}

	private void appendRunStarted(Attempt attempt, boolean resumed) {
		Map<String, Object> detail = new LinkedHashMap<>();
		detail.put("mode", attempt.mode());
		detail.put("resumed", resumed);
		// The viewer shows these as skipped, and derives the practice banner from the others.
		detail.put("skippedSteps", numbers(step -> !step.definition().runsIn(attempt.mode())));
		detail.put("placeholderSteps", numbers(Step::placeholder));
		journal.append(attempt, null, RunEventKind.RUN_STARTED,
				resumed ? "Welcome back! I carry on where I stopped." : "Hello! I am starting today's run.", detail);
	}

	private List<Integer> numbers(Predicate<Step> filter) {
		return steps.values().stream().filter(filter).map(step -> step.definition().number()).toList();
	}

	private void startStep(Attempt attempt, DailyStep step, String inputJson, Instant now) {
		transaction.executeWithoutResult(status -> {
			repository.startStep(attempt, step, inputJson, now);
			journal.append(attempt, step, RunEventKind.STEP_STARTED,
					"Step " + step.number() + " of " + DailyStep.values().length + ": " + step.friendlyName(),
					Map.of("input", jsonMapper.readTree(inputJson)));
		});
	}

	/** {@code message} is the reason of a failed step, or the gap of a partial one. */
	private void finishStep(Attempt attempt, DailyStep step, RunStatus result, String outputJson, String message,
			Instant startedAt) {
		Instant now = clock.instant();
		Map<String, Object> detail = new LinkedHashMap<>();
		detail.put("status", result);
		detail.put("durationMs", Duration.between(startedAt, now).toMillis());
		if (outputJson != null) {
			detail.put("output", jsonMapper.readTree(outputJson));
		}
		String sentence = "Step " + step.number() + switch (result) {
			case FAILED -> " did not finish.";
			case PARTIAL -> " is done, but something was missing: " + message;
			default -> " is done.";
		};
		transaction.executeWithoutResult(status -> {
			if (result == RunStatus.FAILED) {
				journal.append(attempt, step, RunEventKind.PROBLEM, problem(step, message), null);
			}
			journal.append(attempt, step, RunEventKind.STEP_FINISHED, sentence, detail);
			repository.finishStep(attempt, step, result, outputJson, message, now);
		});
	}

	private static String problem(DailyStep step, String reason) {
		return "Step " + step.number() + " has a problem: " + reason;
	}

	/** Reports a problem that comes with no change of status. Never hides the problem itself. */
	private void appendProblem(Attempt attempt, DailyStep step, String message) {
		try {
			journal.append(attempt, step, RunEventKind.PROBLEM, message, null);
		}
		catch (RuntimeException ex) {
			log.warn("The problem of run {} is missing in its journal: {}", attempt.runId(), reason(ex));
		}
	}

	private void appendRunFinished(Attempt attempt, RunStatus result, String message) {
		Map<String, Object> detail = new LinkedHashMap<>();
		detail.put("status", result);
		if (message != null) {
			detail.put("reason", message);
		}
		journal.append(attempt, null, RunEventKind.RUN_FINISHED, switch (result) {
			case SUCCEEDED -> "All done for today!";
			case PARTIAL -> "All done, but something was missing.";
			default -> "I had to stop because of a problem.";
		}, detail);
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
			transaction.executeWithoutResult(tx -> {
				// The event comes first, because only a running run accepts events.
				appendRunFinished(attempt, status, message);
				repository.finishRun(attempt, status, message, clock.instant());
			});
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
