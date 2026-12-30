package com.jobhuntagent.domain;

/** How a model call ended. RUNNING stays only if the app was stopped during the call. */
public enum LlmOutcome {
	RUNNING, SUCCEEDED, FAILED, LIMIT_REACHED, SIGNED_OUT
}
