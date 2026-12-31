package com.jobhuntagent.app.settings;

import javax.sql.DataSource;

import org.springframework.boot.autoconfigure.AbstractDependsOnBeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Offers the sections as beans, so that a class depends only on the one it uses. */
@Configuration(proxyBeanMethods = false)
public class SettingsConfig {

	@Bean
	LoginSettings loginSettings(JobHuntSettings settings) {
		return settings.login();
	}

	@Bean
	PathSettings pathSettings(JobHuntSettings settings) {
		return settings.paths();
	}

	@Bean
	LlmSettings llmSettings(JobHuntSettings settings) {
		return settings.models();
	}

	@Bean
	ScoringSettings scoringSettings(JobHuntSettings settings) {
		return settings.scoring();
	}

	@Bean
	CostSettings costSettings(JobHuntSettings settings) {
		return settings.cost();
	}

	@Bean
	LinkedInSettings linkedInSettings(JobHuntSettings settings) {
		return settings.linkedin();
	}

	@Bean
	RelevanceSettings relevanceSettings(JobHuntSettings settings) {
		return settings.relevance();
	}

	@Bean
	OutreachSettings outreachSettings(JobHuntSettings settings) {
		return settings.outreach();
	}

	/** Static, because it has to exist before any other bean. */
	@Bean
	static SettingsBeforeDatabase settingsBeforeDatabase() {
		return new SettingsBeforeDatabase();
	}

	/** Otherwise the database would refuse a wrong password before the settings are checked. */
	static class SettingsBeforeDatabase extends AbstractDependsOnBeanFactoryPostProcessor {

		SettingsBeforeDatabase() {
			super(DataSource.class, JobHuntSettings.class);
		}

	}

}
