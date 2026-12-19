package com.jobhuntagent.app.run;

/**
 * Result of a step that did not fail. {@code output} is stored as JSON and can be read by
 * later steps. {@code gap} says what was missing, e.g. an unreachable source; it is null
 * when the step is complete.
 */
public record StepResult(Object output, String gap) {

	public static StepResult complete(Object output) {
		return new StepResult(output, null);
	}

	/** The run continues, but ends as PARTIAL. */
	public static StepResult withGap(Object output, String gap) {
		return new StepResult(output, gap);
	}

}
