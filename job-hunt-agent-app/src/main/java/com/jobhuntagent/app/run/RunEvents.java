package com.jobhuntagent.app.run;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * Tells the user what a step is doing, live and in plain words. Each call adds one entry to
 * the journal of the agent; messages are short sentences without jargon, and everything
 * technical goes into the details. A call never fails the step: an entry that cannot be
 * stored is dropped.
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
