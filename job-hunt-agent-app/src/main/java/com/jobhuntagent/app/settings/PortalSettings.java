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
 * the file. {@code autoPerDay} and {@code manualPerDay} are null unless this portal differs
 * from {@link JobHuntSettings.Apply}.
 */
public record PortalSettings(
		@NotNull @Pattern(regexp = "[a-z0-9-]+", message = "must be lower-case letters, digits and dashes") String name,
		@NotNull @Pattern(regexp = "https://.+", message = "must start with https://") String url,
		@DefaultValue("true") boolean enabled, @NotEmpty List<@NotNull ApplyMethod> applyMethods,
		@NotEmpty List<@NotBlank String> searchQueries, @DefaultValue("10") @Min(0) int dailyCap,
		@DefaultValue("30") @Min(1) int minDelaySeconds, @DefaultValue("90") @Min(1) int maxDelaySeconds,
		@DefaultValue("15") @Min(0) @Max(50) int maxJobsRead, @Min(0) Integer autoPerDay, @Min(0) Integer manualPerDay) {

	static final String LINKEDIN = "linkedin";

	@AssertTrue(message = "must not have a min-delay-seconds above its max-delay-seconds")
	public boolean isDelayRangeValid() {
		return minDelaySeconds <= maxDelaySeconds;
	}

	@AssertTrue(message = "must have EASY_APPLY as the only apply method of LinkedIn")
	public boolean isApplyMethodsAllowed() {
		return !LINKEDIN.equals(name) || applyMethods == null || applyMethods.equals(List.of(ApplyMethod.EASY_APPLY));
	}

	/** Applications the agent may send here per day. The cap of the portal always wins. */
	public int autoLimit(JobHuntSettings.Apply apply) {
		return Math.min(dailyCap, (autoPerDay != null) ? autoPerDay : apply.autoPerPortal());
	}

	/** Jobs per day that are handed to the user, who applies on the company's own site. */
	public int manualLimit(JobHuntSettings.Apply apply) {
		return (manualPerDay != null) ? manualPerDay : apply.manualPerPortal();
	}

}
