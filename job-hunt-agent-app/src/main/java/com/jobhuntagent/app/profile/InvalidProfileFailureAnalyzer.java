package com.jobhuntagent.app.profile;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/** Shows a short startup error instead of a stack trace. Registered in spring.factories. */
class InvalidProfileFailureAnalyzer extends AbstractFailureAnalyzer<InvalidProfileException> {

	@Override
	protected FailureAnalysis analyze(Throwable rootFailure, InvalidProfileException cause) {
		return new FailureAnalysis(cause.getMessage(),
				"Set PROFILE_CONFIG_DIR to the folder with profile-facts.yaml and keyword-bank.yaml, and fix the "
						+ "problems listed above. The format is described in config-samples/README.md.",
				cause);
	}

}
