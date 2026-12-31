package com.jobhuntagent.app.profile;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/** Shows a short startup error instead of a stack trace. Registered in spring.factories. */
class InvalidProfileFailureAnalyzer extends AbstractFailureAnalyzer<InvalidProfileException> {

	@Override
	protected FailureAnalysis analyze(Throwable rootFailure, InvalidProfileException cause) {
		return new FailureAnalysis(cause.getMessage(),
				"Fix the problems listed above. The folder of the files is jobhunt.paths.profile in "
						+ "private/config/settings.yaml. The format is described in private.example/README.md.",
				cause);
	}

}
