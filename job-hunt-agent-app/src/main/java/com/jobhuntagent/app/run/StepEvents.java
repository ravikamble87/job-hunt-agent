package com.jobhuntagent.app.run;

import java.util.LinkedHashMap;
import java.util.Map;

import com.jobhuntagent.app.run.RunRepository.Attempt;
import com.jobhuntagent.app.run.RunRepository.AttemptLostException;
import com.jobhuntagent.domain.DailyStep;
import com.jobhuntagent.domain.RunEventKind;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The events of one step in one attempt. */
class StepEvents implements RunEvents {

	private static final Logger log = LoggerFactory.getLogger(StepEvents.class);

	private final RunEventJournal journal;

	private final Attempt attempt;

	private final DailyStep step;

	StepEvents(RunEventJournal journal, Attempt attempt, DailyStep step) {
		this.journal = journal;
		this.attempt = attempt;
		this.step = step;
	}

	@Override
	public void say(String message) {
		append(RunEventKind.SAY, message, null);
	}

	@Override
	public void detail(String message, Object detail) {
		append(RunEventKind.SAY, message, detail);
	}

	@Override
	public void toolCall(String message, String tool, Object input, Object output) {
		// Not Map.of, which rejects null values.
		Map<String, Object> detail = new LinkedHashMap<>();
		detail.put("tool", tool);
		detail.put("input", input);
		detail.put("output", output);
		append(RunEventKind.TOOL_CALL, message, detail);
	}

	@Override
	public void check(String message, boolean passed, Object detail) {
		Map<String, Object> details = new LinkedHashMap<>();
		details.put("passed", passed);
		details.put("checked", detail);
		append(RunEventKind.CHECK, message, details);
	}

	@Override
	public void prompt(String model, String prompt, Object inputs) {
		Map<String, Object> detail = new LinkedHashMap<>();
		detail.put("model", model);
		detail.put("prompt", prompt);
		detail.put("input", inputs);
		append(RunEventKind.PROMPT, "I am asking the AI a question.", detail);
	}

	@Override
	public void modelReply(ModelReply reply) {
		Map<String, Object> detail = new LinkedHashMap<>();
		detail.put("model", reply.model());
		detail.put("reply", reply.text());
		detail.put("inputTokens", reply.inputTokens());
		detail.put("outputTokens", reply.outputTokens());
		detail.put("costInr", reply.costInr());
		detail.put("durationMs", reply.latency().toMillis());
		append(RunEventKind.MODEL_REPLY, "The AI has answered.", detail);
	}

	private void append(RunEventKind kind, String message, Object detail) {
		try {
			journal.appendNow(attempt, step, kind, message, detail);
		}
		catch (AttemptLostException ex) {
			log.debug("Dropped an event: {}", ex.getMessage());
		}
		catch (RuntimeException ex) {
			// Only the type: the message of a database error can repeat the content of the row.
			log.warn("An event of kind {} of run {} was not stored: {}", kind, attempt.runId(), ex.getClass().getName());
		}
	}

}
