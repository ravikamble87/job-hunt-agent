package com.jobhuntagent.app.llm;

import com.jobhuntagent.domain.LlmOutcome;

/**
 * There is no answer. The message is for the user. A step that can do without the AI catches
 * this and reports a gap, so that the run continues.
 */
public class LlmException extends Exception {

	private final LlmOutcome outcome;

	public LlmException(LlmOutcome outcome, String message) {
		super(message);
		this.outcome = outcome;
	}

	public LlmException(LlmOutcome outcome, String message, Throwable cause) {
		super(message, cause);
		this.outcome = outcome;
	}

	public LlmOutcome outcome() {
		return outcome;
	}

	/** True if every further call would fail as well, until the limit is over or the user signs in. */
	public boolean paused() {
		return outcome == LlmOutcome.LIMIT_REACHED || outcome == LlmOutcome.SIGNED_OUT;
	}

}
