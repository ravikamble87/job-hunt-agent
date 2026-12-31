package com.jobhuntagent.app.settings;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code testUrl} is optional and only used by the tests, which delete what they find there. */
public record DatabaseSettings(
		@DefaultValue("jdbc:postgresql://localhost:5432/jobhuntagent") @NotNull @Pattern(regexp = "jdbc:postgresql://.+", message = "must start with jdbc:postgresql://") String url,
		@DefaultValue("jobhunt") @NotBlank String username,
		@NotBlank @Pattern(regexp = JobHuntSettings.FILLED_IN,
				message = JobHuntSettings.NOT_FILLED_IN) String password,
		@Pattern(regexp = "jdbc:postgresql://[^?]+_test(\\?.*)?",
				message = "must name a database that ends in _test") String testUrl) {

	/** Keeps the password out of logs. */
	@Override
	public String toString() {
		return "DatabaseSettings[url=" + url + ", username=" + username + "]";
	}

}
