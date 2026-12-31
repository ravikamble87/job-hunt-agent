package com.jobhuntagent.app.settings;

import java.util.List;

import com.jobhuntagent.domain.ApplyMethod;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * One job portal. The name is text and not an enum, so that a new portal is a new entry in
 * the file. {@code dailyCap} is null unless this portal differs from
 * {@link JobHuntSettings.Apply}. {@code searchUrl} is for portals the app has no own code for.
 */
public record PortalSettings(
		@NotNull @Pattern(regexp = "[a-z0-9-]+", message = "must be lower-case letters, digits and dashes") String name,
		@NotNull @Pattern(regexp = "https://.+", message = "must start with https://") String url,
		@DefaultValue("true") boolean enabled, @DefaultValue("QUICK") @NotEmpty List<@NotNull ApplyMethod> applyMethods,
		@DefaultValue({ "Java Technical Lead", "Java Architect" }) @NotEmpty List<@NotBlank String> searchQueries,
		@Min(0) Integer dailyCap, @DefaultValue("30") @Min(1) int minDelaySeconds,
		@DefaultValue("90") @Min(1) int maxDelaySeconds, @DefaultValue("15") @Min(0) @Max(50) int maxJobsRead,
		@Pattern(regexp = "https://.*\\{query}.*",
				message = "must start with https:// and contain {query}") String searchUrl) {

	public static final String LINKEDIN = "linkedin";

	@AssertTrue(message = "must not have a minDelaySeconds above its maxDelaySeconds")
	public boolean isDelayRangeValid() {
		return minDelaySeconds <= maxDelaySeconds;
	}

	@AssertTrue(message = "must have EASY_APPLY as the only apply method of LinkedIn")
	public boolean isApplyMethodsAllowed() {
		return !isLinkedIn() || applyMethods == null || applyMethods.equals(List.of(ApplyMethod.EASY_APPLY));
	}

	/** Only the LinkedIn agents may go there. */
	public boolean isLinkedIn() {
		return LINKEDIN.equals(name) || (url != null && url.matches("https://([a-z]+\\.)?linkedin\\.com(/.*)?"));
	}

	/** Applications per day here. */
	public int dailyLimit(JobHuntSettings.Apply apply) {
		return (dailyCap != null) ? dailyCap : apply.perPortalDailyCap();
	}

}
