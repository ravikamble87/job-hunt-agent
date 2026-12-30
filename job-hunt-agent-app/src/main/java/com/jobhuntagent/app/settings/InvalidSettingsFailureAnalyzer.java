package com.jobhuntagent.app.settings;

import java.util.List;
import java.util.Locale;

import org.springframework.boot.context.properties.ConfigurationPropertiesBindException;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.UnboundConfigurationPropertiesException;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;

/**
 * Lists every problem in the settings file. Replaces the analyzers of Spring Boot, because
 * those print the rejected values, and here these can be passwords.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
class InvalidSettingsFailureAnalyzer extends AbstractFailureAnalyzer<ConfigurationPropertiesBindException> {

	@Override
	protected FailureAnalysis analyze(Throwable rootFailure, ConfigurationPropertiesBindException cause) {
		if (cause.getBeanType() != JobHuntSettings.class) {
			return null;
		}
		return new FailureAnalysis("The settings cannot be used:\n- " + String.join("\n- ", problems(cause)),
				"Fix them in private/settings.yaml. config-samples/settings.example.yaml explains every setting.",
				cause);
	}

	private List<String> problems(ConfigurationPropertiesBindException cause) {
		BindValidationException invalid = findCause(cause, BindValidationException.class);
		if (invalid != null) {
			return invalid.getValidationErrors().getAllErrors().stream().map(this::describe).sorted().toList();
		}
		UnboundConfigurationPropertiesException unknown = findCause(cause,
				UnboundConfigurationPropertiesException.class);
		if (unknown != null) {
			return unknown.getUnboundProperties()
				.stream()
				.map(property -> property.getName() + " is not a known setting")
				.sorted()
				.toList();
		}
		BindException unreadable = findCause(cause, BindException.class);
		return List.of((unreadable != null) ? unreadable.getName() + " has a value of the wrong type"
				: "they could not be read");
	}

	private String describe(ObjectError error) {
		String field = (error instanceof FieldError fieldError) ? "." + kebabCase(fieldError.getField()) : "";
		return "jobhunt" + field + " " + error.getDefaultMessage();
	}

	/** The names as they are written in the file: "minimumScore" becomes "minimum-score". */
	private static String kebabCase(String field) {
		return field.replaceAll("([a-z0-9])([A-Z])", "$1-$2").toLowerCase(Locale.ROOT);
	}

}
