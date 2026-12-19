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

	private final Map<Integer, String> outputs;

	private final JsonMapper jsonMapper;

	StepContext(long runId, LocalDate runDate, RunMode mode, Map<Integer, String> outputs, JsonMapper jsonMapper) {
		this.runId = runId;
		this.runDate = runDate;
		this.mode = mode;
		this.outputs = Map.copyOf(outputs);
		this.jsonMapper = jsonMapper;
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

	/**
	 * Output of an earlier step, or empty if it did not run in this mode. Always read from
	 * the stored JSON, so a resumed run sees exactly what an uninterrupted one would.
	 */
	public <T> Optional<T> output(DailyStep step, Class<T> type) {
		return Optional.ofNullable(outputs.get(step.number())).map(json -> jsonMapper.readValue(json, type));
	}

}
