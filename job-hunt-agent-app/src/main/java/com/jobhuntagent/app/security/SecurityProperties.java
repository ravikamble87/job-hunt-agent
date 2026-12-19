package com.jobhuntagent.app.security;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Checked at startup: an empty token must never become a valid one. */
@Validated
@ConfigurationProperties("app.security")
record SecurityProperties(@NotBlank @Email String allowedEmail, @NotBlank @Size(min = 32) String runTriggerToken) {

	/** Keeps the token out of logs. */
	@Override
	public String toString() {
		return "SecurityProperties[allowedEmail=" + allowedEmail + "]";
	}

}
