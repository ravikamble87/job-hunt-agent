package com.jobhuntagent.app.run;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * Tells the user what a step is doing, live and in plain words. Each call adds one entry to
 * the journal of the run; messages are short sentences without jargon, and everything
 * technical goes into the details. A call never fails the step: an entry that cannot be
 * stored is dropped.
 * <p>
 * Steps normally use the shortcuts on {@link StepContext}. {@link #prompt} and
 * {@link #modelReply} are not for steps but for the LLM gateway of Phase 2. It is the only
 * class that may hold a Spring AI client, takes the {@code StepContext} as a parameter, and
 * around every model call does the following:
 * <pre>{@code
 * context.events().prompt(model, promptText, inputs);
 * ... call the model, write the llm_cost_ledger row ...
 * context.events().modelReply(new ModelReply(model, text, inputTokens, outputTokens, costInr, latency));
 * }</pre>
 * So every call shows up in the viewer without any code in the step.
 */
public interface RunEvents {

	void say(String message);

	/** A sentence with details behind it; {@code detail} is stored as JSON. */
	void detail(String message, Object detail);

	/** The step used a tool, such as a mailbox search. */
	void toolCall(String message, String tool, Object input, Object output);

	/** The step checked something, such as a draft against the profile. */
	void check(String message, boolean passed, Object detail);

	/** The exact text sent to a model, and the values it was built from (may be null). */
	void prompt(String model, String prompt, Object inputs);

	void modelReply(ModelReply reply);

	record ModelReply(String model, String text, int inputTokens, int outputTokens, BigDecimal costInr,
			Duration latency) {
	}

}
