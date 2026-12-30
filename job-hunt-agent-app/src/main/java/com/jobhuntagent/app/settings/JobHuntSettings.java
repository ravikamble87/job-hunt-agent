package com.jobhuntagent.app.settings;

import java.util.List;

import com.jobhuntagent.domain.ApplyMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Everything in private/settings.yaml, checked at startup; config-samples/settings.example.yaml
 * explains each value. One tree instead of a bean per section, so that a mistyped key anywhere
 * is an error and all problems are reported together. Other classes ask only for the section
 * they need (see {@link SettingsConfig}).
 */
@Validated
@ConfigurationProperties(prefix = "jobhunt", ignoreUnknownFields = false)
public record JobHuntSettings(@NotBlank @Email String applicationEmail, @Valid @DefaultValue Server server,
		@NotNull @Valid LoginSettings login, @NotNull @Valid DatabaseSettings database,
		@Valid @DefaultValue PathSettings paths, @Valid @DefaultValue Run run, @Valid @DefaultValue Apply apply,
		@NotNull @Valid ScoringSettings scoring, @Valid @DefaultValue Linkedin linkedin, @NotNull @Valid LlmSettings llm,
		@NotEmpty List<@Valid PortalSettings> portals) {

	/** Marks values that were copied from the example file and never filled in. */
	static final String FILLED_IN = "(?s)(?!change-me).*";

	static final String NOT_FILLED_IN = "still has the value of the example file";

	@AssertTrue(message = "must list each portal only once")
	public boolean isPortalsUnique() {
		return portals == null || portals.stream().map(PortalSettings::name).distinct().count() == portals.size();
	}

	public record Server(@DefaultValue("8080") @Min(1) @Max(65535) int port) {
	}

	public record Run(@DefaultValue("4") @Min(1) @Max(10) int maxParallelPortals) {
	}

	/**
	 * Limits are per Indian calendar day. {@code totalDailyCap} 0 means no limit in total; for
	 * the values per portal, 0 means none.
	 */
	public record Apply(@DefaultValue("APPROVE_FIRST") @NotNull ApplyMode mode,
			@DefaultValue("8") @Min(1) @Max(10) int minMatchScore, @DefaultValue("100") @Min(0) int totalDailyCap,
			@DefaultValue("1") @Min(0) int autoPerPortal, @DefaultValue("1") @Min(0) int manualPerPortal) {
	}

	/** Limits per Indian calendar day; 0 turns the action off. */
	public record Linkedin(@DefaultValue("5") @Min(0) int dailyInvites, @DefaultValue("5") @Min(0) int dailyMessages) {
	}

}
