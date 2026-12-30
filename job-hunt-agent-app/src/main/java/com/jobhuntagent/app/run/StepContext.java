package com.jobhuntagent.app.run;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

import com.jobhuntagent.domain.DailyStep;
import com.jobhuntagent.domain.RunMode;
import tools.jackson.databind.json.JsonMapper;

/** What a step knows about its run, including the outputs of the steps before it. */
public class StepContext {

	private final long runId;

	private final LocalDate runDate;

	private final RunMode mode;

	private final DailyStep step;

	private final Map<Integer, String> outputs;

	private final JsonMapper jsonMapper;

	private final RunEvents events;

	StepContext(long runId, LocalDate runDate, RunMode mode, DailyStep step, Map<Integer, String> outputs,
			JsonMapper jsonMapper, RunEvents events) {
		this.runId = runId;
		this.runDate = runDate;
		this.mode = mode;
		this.step = step;
		this.outputs = Map.copyOf(outputs);
		this.jsonMapper = jsonMapper;
		this.events = events;
	}

	public long runId() {
		return runId;
	}

	/** The business date of the run; use it instead of asking a clock for "today". */
	public LocalDate runDate() {
		return runDate;
	}

	public RunMode mode() {
		return mode;
	}

	/** The step this context was made for. */
	public DailyStep step() {
		return step;
	}

	/**
	 * Output of an earlier step, or empty if it did not run in this mode. Always read from
	 * the stored JSON, so a resumed run sees exactly what an uninterrupted one would.
	 */
	public <T> Optional<T> output(DailyStep step, Class<T> type) {
		return Optional.ofNullable(outputs.get(step.number())).map(json -> jsonMapper.readValue(json, type));
	}

	/** Tells the user in one plain sentence what is happening. */
	public void say(String message) {
		events.say(message);
	}

	/** Like {@link #say}, with details the user can open. */
	public void detail(String message, Object detail) {
		events.detail(message, detail);
	}

	public void toolCall(String message, String tool, Object input, Object output) {
		events.toolCall(message, tool, input, output);
	}

	public void check(String message, boolean passed, Object detail) {
		events.check(message, passed, detail);
	}

	/** All kinds of events, for the LLM gateway; a step uses the methods above. */
	public RunEvents events() {
		return events;
	}

}
