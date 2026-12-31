package com.jobhuntagent.app.settings;

import org.springframework.boot.context.config.ConfigDataNotFoundException;
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

/** The app imports only its own settings files, so a missing import is always one of these. */
@Order(Ordered.HIGHEST_PRECEDENCE)
class MissingSettingsFailureAnalyzer extends AbstractFailureAnalyzer<ConfigDataNotFoundException> {

	@Override
	protected FailureAnalysis analyze(Throwable rootFailure, ConfigDataNotFoundException cause) {
		return new FailureAnalysis("A settings file was not found: " + cause.getReferenceDescription(),
				"Copy the folder private.example to private and fill in private/config, and start the app "
						+ "from the root of the repository. Another place can be set in JOBHUNT_CONFIG_DIR.",
				cause);
	}

}
