package com.jobhuntagent.app.settings;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import org.springframework.boot.context.properties.bind.DefaultValue;

/** For the LinkedIn agents. The daily numbers are per Indian calendar day; 0 turns the action off. */
public record LinkedInSettings(@DefaultValue(DEFAULT_QUERY) @NotBlank String postQuery,
		@DefaultValue("24") @Min(1) @Max(720) int postsPastHours, @DefaultValue("30") @Min(1) @Max(100) int postsToScan,
		@DefaultValue("5") @Min(0) int draftsForTopN,
		// LinkedIn itself accepts at most 300.
		@DefaultValue("250") @Min(50) @Max(300) int connectionNoteMaxChars, @DefaultValue("5") @Min(0) int dailyInvites,
		@DefaultValue("5") @Min(0) int dailyMessages, @DefaultValue("45") @Min(1) int minDelaySeconds,
		@DefaultValue("120") @Min(1) int maxDelaySeconds, @DefaultValue("5") @Min(0) @Max(50) int maxCompaniesPerRun) {

	static final String DEFAULT_QUERY = "(\"Java Developer\" OR \"Senior Java Developer\" OR \"Java Backend\" OR "
			+ "\"Java Tech Lead\" OR \"Java Architect\") AND (\"hiring\" OR \"opening\" OR \"looking for\" OR \"opportunity\")";

	@AssertTrue(message = "must not have a minDelaySeconds above its maxDelaySeconds")
	public boolean isDelayRangeValid() {
		return minDelaySeconds <= maxDelaySeconds;
	}

}
