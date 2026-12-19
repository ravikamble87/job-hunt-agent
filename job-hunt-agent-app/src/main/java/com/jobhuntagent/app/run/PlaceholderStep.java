package com.jobhuntagent.app.run;

import java.util.Map;

import com.jobhuntagent.domain.DailyStep;

/** Stands in for a step that is not built yet: does nothing and says so in its output. */
record PlaceholderStep(DailyStep definition) implements Step {

	@Override
	public StepResult execute(StepContext context) {
		return StepResult.complete(Map.of("placeholder", true));
	}

}
