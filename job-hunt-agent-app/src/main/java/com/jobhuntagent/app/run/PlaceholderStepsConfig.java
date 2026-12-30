package com.jobhuntagent.app.run;

import com.jobhuntagent.domain.DailyStep;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** One bean per step that is not built yet. Remove a method when its real step arrives. */
@Configuration(proxyBeanMethods = false)
class PlaceholderStepsConfig {

	private final RunProperties properties;

	PlaceholderStepsConfig(RunProperties properties) {
		this.properties = properties;
	}

	@Bean
	Step connectionsStep() {
		return placeholder(DailyStep.CONNECTIONS);
	}

	@Bean
	Step statusCheckStep() {
		return placeholder(DailyStep.STATUS_CHECK);
	}

	@Bean
	Step activeProcessesStep() {
		return placeholder(DailyStep.ACTIVE_PROCESSES);
	}

	@Bean
	Step acceleratorsStep() {
		return placeholder(DailyStep.ACCELERATORS_1_AND_9);
	}

	@Bean
	Step deepResearchStep() {
		return placeholder(DailyStep.DEEP_RESEARCH);
	}

	@Bean
	Step contactsStep() {
		return placeholder(DailyStep.CONTACTS);
	}

	@Bean
	Step dedupeStep() {
		return placeholder(DailyStep.DEDUPE);
	}

	@Bean
	Step nextStepsStep() {
		return placeholder(DailyStep.NEXT_STEPS);
	}

	private Step placeholder(DailyStep definition) {
		return new PlaceholderStep(definition, properties.placeholderPause());
	}

}
