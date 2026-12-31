package com.jobhuntagent.app.settings;

import java.util.List;
import java.util.Map;

import com.jobhuntagent.domain.ApplyMode;
import com.jobhuntagent.domain.Phase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Everything in private/config, checked at startup; private.example/config explains each value.
 * One tree instead of a bean per section, so that a mistyped key anywhere is an error and all
 * problems are reported together. Other classes ask only for the section they need (see
 * {@link SettingsConfig}).
 */
@Validated
@ConfigurationProperties(prefix = "jobhunt", ignoreUnknownFields = false)
public record JobHuntSettings(@NotBlank @Email String applicationEmail, @Valid @DefaultValue Server server,
		@NotNull @Valid LoginSettings login, @NotNull @Valid DatabaseSettings database,
		@Valid @DefaultValue PathSettings paths, @Valid @DefaultValue Run run, @Valid @DefaultValue Phases phases,
		@Valid @DefaultValue Apply apply, @Valid @DefaultValue ScoringSettings scoring,
		@Valid @DefaultValue LinkedInSettings linkedin, @Valid @DefaultValue RelevanceSettings relevance,
		@Valid @DefaultValue OutreachSettings outreach, @Valid @DefaultValue LlmSettings models,
		@Valid @DefaultValue CostSettings cost, List<@Valid PortalSettings> portals) {

	/** Marks values that were copied from the example file and never filled in. */
	static final String FILLED_IN = "(?s)(?!change-me).*";

	static final String NOT_FILLED_IN = "still has the value of the example file";

	public JobHuntSettings {
		portals = (portals != null) ? portals : List.of();
		login = (login != null && login.allowedEmail() == null) ? login.withAllowedEmail(applicationEmail) : login;
	}

	@AssertTrue(message = "must list each portal only once")
	public boolean isPortalsUnique() {
		return portals.stream().map(PortalSettings::name).distinct().count() == portals.size();
	}

	public record Server(@DefaultValue("8080") @Min(1) @Max(65535) int port) {
	}

	public record Run(@DefaultValue("true") boolean autoStartAtLogon,
			@DefaultValue("60") @Min(1) @Max(600) int totalTimeBudgetMinutes,
			@DefaultValue("4") @Min(1) @Max(10) int maxParallelPortals) {
	}

	/** Phase 4 is the user's own work in the dashboard, so it has no budget. */
	public record Phases(@Valid @DefaultValue Budgets timeBudgetMinutes) {

		public record Budgets(@DefaultValue("30") @Min(1) int phase1, @DefaultValue("15") @Min(1) int phase2,
				@DefaultValue("15") @Min(1) int phase3, @DefaultValue("5") @Min(1) int phase5) {
		}

		public Map<Phase, Integer> minutes() {
			return Map.of(Phase.PORTALS, timeBudgetMinutes.phase1(), Phase.LINKEDIN_POSTS, timeBudgetMinutes.phase2(),
					Phase.TARGET_COMPANIES, timeBudgetMinutes.phase3(), Phase.CLOSE_AND_EXPORT,
					timeBudgetMinutes.phase5());
		}

	}

	/** Limits are per Indian calendar day. {@code totalDailyCap} 0 means no limit in total. */
	public record Apply(@DefaultValue("APPROVE_FIRST") @NotNull ApplyMode mode,
			@DefaultValue("8") @Min(1) @Max(10) int minMatchScore, @DefaultValue("10") @Min(0) int perPortalDailyCap,
			@DefaultValue("100") @Min(0) int totalDailyCap,
			@DefaultValue("10") @Min(1) @Max(50) int maxJobsPerPortalPerRun) {
	}

}
