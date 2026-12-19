package com.jobhuntagent.app.run;

import com.jobhuntagent.domain.DailyStep;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** One bean per step that is not built yet. Remove a method when its real step arrives. */
@Configuration(proxyBeanMethods = false)
class PlaceholderStepsConfig {

	@Bean
	Step connectionsStep() {
		return new PlaceholderStep(DailyStep.CONNECTIONS);
	}

	@Bean
	Step statusCheckStep() {
		return new PlaceholderStep(DailyStep.STATUS_CHECK);
	}

	@Bean
	Step activeProcessesStep() {
		return new PlaceholderStep(DailyStep.ACTIVE_PROCESSES);
	}

	@Bean
	Step acceleratorsStep() {
		return new PlaceholderStep(DailyStep.ACCELERATORS_1_AND_9);
	}

	@Bean
	Step deepResearchStep() {
		return new PlaceholderStep(DailyStep.DEEP_RESEARCH);
	}

	@Bean
	Step contactsStep() {
		return new PlaceholderStep(DailyStep.CONTACTS);
	}

	@Bean
	Step dedupeStep() {
		return new PlaceholderStep(DailyStep.DEDUPE);
	}

	@Bean
	Step nextStepsStep() {
		return new PlaceholderStep(DailyStep.NEXT_STEPS);
	}

}
