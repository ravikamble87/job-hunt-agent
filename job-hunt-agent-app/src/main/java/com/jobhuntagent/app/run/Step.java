package com.jobhuntagent.app.run;

import java.util.Map;

import com.jobhuntagent.domain.DailyStep;

/**
 * One step of the daily run. Every bean of this type takes part; replacing the placeholder
 * of a {@link DailyStep} is all it takes to add a real one.
 */
public interface Step {

	DailyStep definition();

	/**
	 * Does the work. Throwing any exception fails the step and stops the run; its message is
	 * shown to the user as the reason. Runs on its own virtual thread, which is interrupted
	 * when the run's time is up, so blocking calls must not swallow interrupts.
	 */
	StepResult execute(StepContext context) throws Exception;

	/** What the step works with, stored as JSON next to its output. */
	default Object input(StepContext context) {
		return Map.of("runDate", context.runDate(), "mode", context.mode());
	}

	/** True for a stand-in, so that the viewer can say that this is only practice. */
	default boolean placeholder() {
		return false;
	}

}
