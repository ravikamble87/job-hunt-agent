package com.jobhuntagent.app.settings;

import org.springframework.boot.context.config.ConfigDataNotFoundException;
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

/** The settings file is the only one the app imports, so a missing import is always this file. */
@Order(Ordered.HIGHEST_PRECEDENCE)
class MissingSettingsFailureAnalyzer extends AbstractFailureAnalyzer<ConfigDataNotFoundException> {

	@Override
	protected FailureAnalysis analyze(Throwable rootFailure, ConfigDataNotFoundException cause) {
		return new FailureAnalysis("The settings file was not found: " + cause.getReferenceDescription(),
				"Copy config-samples/settings.example.yaml to private/settings.yaml and fill it in, and start the app "
						+ "from the root of the repository. Another place can be set in JOBHUNT_SETTINGS_FILE.",
				cause);
	}

}
