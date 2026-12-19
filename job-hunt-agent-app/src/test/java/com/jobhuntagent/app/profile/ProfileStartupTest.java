package com.jobhuntagent.app.profile;

import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

class ProfileStartupTest {

	private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
		.withUserConfiguration(TestConfig.class);

	@Test
	void startsWithValidFiles() {
		contextRunner.withPropertyValues("app.profile.config-dir=../config-samples")
			.run(context -> assertThat(context).hasNotFailed().hasSingleBean(CandidateProfile.class));
	}

	@Test
	void doesNotStartWithoutAFolderAndSaysWhatToDo() {
		contextRunner.run(context -> {
			assertThat(context).hasFailed();
			FailureAnalysis analysis = new InvalidProfileFailureAnalyzer().analyze(context.getStartupFailure());
			assertThat(analysis.getDescription()).contains("PROFILE_CONFIG_DIR is not set");
			assertThat(analysis.getAction()).contains("config-samples/README.md");
		});
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(ProfileProperties.class)
	@Import({ ProfileConfig.class, ProfileLoader.class })
	static class TestConfig {

	}

}
