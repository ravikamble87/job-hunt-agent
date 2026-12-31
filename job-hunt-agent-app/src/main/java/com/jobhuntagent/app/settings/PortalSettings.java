package com.jobhuntagent.app.settings;

import jakarta.validation.Valid;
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
 * {@link JobHuntSettings.Apply}. The rest describes the pages of a
 * portal for which the app has no code of its own: without {@code searchUrl} it is not searched,
 * without {@code apply} its jobs are left to the user.
 */
public record PortalSettings(
		@NotNull @Pattern(regexp = "[a-z0-9-]+", message = "must be lower-case letters, digits and dashes") String name,
		@NotNull @Pattern(regexp = "https://.+", message = "must start with https://") String url,
		@DefaultValue("true") boolean enabled, @DefaultValue("QUICK") @NotEmpty List<@NotNull ApplyMethod> applyMethods,
		@DefaultValue({ "Java Technical Lead", "Java Architect" }) @NotEmpty List<@NotBlank String> searchQueries,
		@Min(0) Integer dailyCap, @DefaultValue("30") @Min(1) int minDelaySeconds,
		@DefaultValue("90") @Min(1) int maxDelaySeconds, @DefaultValue("15") @Min(0) @Max(50) int maxJobsRead,
		@Pattern(regexp = "https://.*\\{query}.*",
				message = "must start with https:// and contain {query}") String searchUrl,
		@DefaultValue("a[href*='/job']") @NotBlank String jobLink, @Valid Refresh refresh, @Valid Apply apply) {

	public static final String LINKEDIN = "linkedin";

	/**
	 * How to upload the resume again. {@code before} and {@code after} are words on buttons to click
	 * around it. The file goes into {@code resumeInput}, a CSS selector, or the window that
	 * {@code resumeButton} opens. {@code proof} is what the page says afterwards, with the day of
	 * today where a date pattern is in braces.
	 */
	public record Refresh(@NotNull @Pattern(regexp = "https://.+", message = "must start with https://") String url,
			@DefaultValue List<@NotBlank String> before, String resumeInput, String resumeButton, String after,
			@DefaultValue List<@NotBlank String> proof) {

		@AssertTrue(message = "must have either resumeInput or resumeButton")
		public boolean isUploadDescribed() {
			return (resumeInput == null) != (resumeButton == null);
		}

		/** What is there when the page has loaded. Without a field to look for, any button will do. */
		public String expected() {
			return (resumeInput != null && before.isEmpty()) ? resumeInput : "button, [role=button]";
		}

	}

	/** The words on the button to apply, and what the portal says when it has worked. */
	public record Apply(@DefaultValue("Apply") @NotBlank String button,
			@DefaultValue("application has been submitted") @NotBlank String confirmation,
			@DefaultValue("Applied") @NotBlank String alreadyApplied) {
	}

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
