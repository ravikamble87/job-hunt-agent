package com.jobhuntagent.app.profile;

import com.jobhuntagent.app.settings.PathSettings;
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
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
		contextRunner.withBean(PathSettings.class, () -> paths("../private.example/input"))
			.run(context -> assertThat(context).hasNotFailed().hasSingleBean(CandidateProfile.class));
	}

	@Test
	void doesNotStartWithoutAFolderAndSaysWhatToDo() {
		contextRunner.withBean(PathSettings.class, () -> paths("no-such-folder")).run(context -> {
			assertThat(context).hasFailed();
			FailureAnalysis analysis = new InvalidProfileFailureAnalyzer().analyze(context.getStartupFailure());
			assertThat(analysis.getDescription()).contains("File not found");
			assertThat(analysis.getAction()).contains("private.example/README.md");
		});
	}

	private static PathSettings paths(String folder) {
		return new PathSettings(folder, "t", "a", "r", "c", ".", "o", "w", "b", null);
	}

	@Configuration(proxyBeanMethods = false)
	@Import({ ProfileConfig.class, ProfileLoader.class })
	static class TestConfig {

	}

}
