package com.jobhuntagent.app.run;

import java.math.BigDecimal;
import java.time.Instant;

import com.jobhuntagent.domain.RunStatus;
import tools.jackson.databind.JsonNode;

/** A step as shown to the user; input and output are passed on as they were stored. */
record StepView(int stepNo, String name, RunStatus status, int attempt, JsonNode input, JsonNode output,
		String errorMessage, BigDecimal costInr, Instant startedAt, Instant finishedAt) {
}
