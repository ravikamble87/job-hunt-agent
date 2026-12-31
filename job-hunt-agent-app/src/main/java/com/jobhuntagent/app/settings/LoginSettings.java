package com.jobhuntagent.app.settings;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Without an {@code allowedEmail} the address of the applications counts. An empty token must never become a valid one, so its length is checked too. */
public record LoginSettings(@Email String allowedEmail,
		@NotBlank @Pattern(regexp = JobHuntSettings.FILLED_IN,
				message = JobHuntSettings.NOT_FILLED_IN) String googleClientId,
		@NotBlank @Pattern(regexp = JobHuntSettings.FILLED_IN,
				message = JobHuntSettings.NOT_FILLED_IN) String googleClientSecret,
		@NotBlank @Size(min = 32, message = "must have at least 32 characters") String runTriggerToken) {

	LoginSettings withAllowedEmail(String email) {
		return new LoginSettings(email, googleClientId, googleClientSecret, runTriggerToken);
	}

	/** Keeps the secrets out of logs. */
	@Override
	public String toString() {
		return "LoginSettings[allowedEmail=" + allowedEmail + "]";
	}

}
