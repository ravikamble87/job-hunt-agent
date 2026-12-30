package com.jobhuntagent.app.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import com.jobhuntagent.app.JobHuntAgentAppApplication;
import com.jobhuntagent.domain.ApplyMode;
import com.jobhuntagent.domain.LlmProvider;
import com.jobhuntagent.domain.LlmTask;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Starts with a real settings file: the example, filled in and then changed in one place. */
@ExtendWith(OutputCaptureExtension.class)
class SettingsStartupTest {

	private static final Path EXAMPLE = Path.of("../config-samples/settings.example.yaml");

	private static final String TOKEN = "test-token-test-token-test-token";

	@TempDir
	private Path folder;

	@Test
	void readsTheExampleOnceItIsFilledIn() throws IOException {
		try (ConfigurableApplicationContext context = start(filledIn())) {
			JobHuntSettings settings = context.getBean(JobHuntSettings.class);

			assertThat(settings.apply()).isEqualTo(new JobHuntSettings.Apply(ApplyMode.APPROVE_FIRST, 8, 100, 1, 1));
			assertThat(settings.run().maxParallelPortals()).isEqualTo(4);
			assertThat(settings.llm().models().pinned(LlmTask.DRAFT)).isEmpty();
			assertThat(settings.llm().gemini().enabled()).isFalse();
			assertThat(settings.portals()).hasSize(10)
				.filteredOn(portal -> !portal.enabled())
				.extracting(PortalSettings::name)
				.containsExactly("linkedin");
			assertThat(settings.paths().trackerFile()).isAbsolute().endsWithRaw(Path.of("private/trackers/tracker.xlsx"));
		}
	}

	@Test
	void anUntouchedExampleIsRejectedWithAllItsProblems(CapturedOutput output) throws IOException {
		assertDoesNotStart(Files.readString(EXAMPLE));

		assertThat(output).contains("jobhunt.login.google-client-id still has the value of the example file")
			.contains("jobhunt.login.run-trigger-token must have at least 32 characters")
			.contains("jobhunt.database.password still has the value of the example file")
			.contains("Fix them in private/settings.yaml");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			min-match-score: 8              | min-match-score: 11             | jobhunt.apply.min-match-score must be less than
			min-match-score: 8              | min-match-score: high           | jobhunt.apply.min-match-score has a value of the wrong type
			min-match-score: 8              | min-match-scor: 8               | jobhunt.apply.min-match-scor is not a known setting
			total-daily-cap: 100            | total-daily-cap: -1             | jobhunt.apply.total-daily-cap must be greater than
			mode: APPROVE_FIRST             | mode: ALWAYS                    | jobhunt.apply.mode has a value of the wrong type
			max-parallel-portals: 4         | max-parallel-portals: 0         | jobhunt.run.max-parallel-portals must be greater than
			points: 3                       | points: 4                       | must have criteria whose points add up to 10
			name: foundit                   | name: naukri                    | must list each portal only once
			name: foundit                   | name: Found It                  | must be lower-case letters
			url: https://www.foundit.in     | url: foundit.in                 | must start with https://
			jobhuntagent_test               | jobhuntagent                    | jobhunt.database.test-url must name a database that ends in _test
			""")
	void aMistakeIsNamed(String original, String replacement, String message, CapturedOutput output)
			throws IOException {
		String content = filledIn();
		assertThat(content).contains(original);

		assertDoesNotStart(content.replaceFirst(original, replacement));

		assertThat(output).contains(message);
	}

	@Test
	void linkedinAllowsOnlyEasyApply(CapturedOutput output) throws IOException {
		String content = filledIn();
		int linkedin = content.indexOf("- name: linkedin");

		assertDoesNotStart(content.substring(0, linkedin) + content.substring(linkedin).replace("EASY_APPLY", "BULK"));

		assertThat(output).contains("must have EASY_APPLY as the only apply method of LinkedIn");
	}

	@Test
	void aPortalCanDifferFromTheGeneralLimits() throws IOException {
		String content = filledIn().replaceFirst("name: naukri", "name: naukri\n      auto-per-day: 25\n      manual-per-day: 0")
			.replaceFirst("name: foundit", "name: foundit\n      auto-per-day: 3");
		try (ConfigurableApplicationContext context = start(content)) {
			JobHuntSettings settings = context.getBean(JobHuntSettings.class);

			// 25 is more than the daily cap of the portal, which is 10.
			assertThat(settings.portals()).extracting(portal -> portal.autoLimit(settings.apply()))
				.startsWith(10, 3, 1);
			assertThat(settings.portals()).extracting(portal -> portal.manualLimit(settings.apply()))
				.startsWith(0, 1, 1);
		}
	}

	@Test
	void aModelCanBePinnedAndGeminiTurnedOn(CapturedOutput output) throws IOException {
		String gemini = "gemini:\n      api-key: hidden\n";
		assertDoesNotStart(filledIn().replace("claude:\n", gemini + "    claude:\n"));
		assertThat(output).contains("needs a model when api-key is set").doesNotContain("hidden");

		String content = filledIn().replace("claude:\n", gemini
				+ "      model: some-model\n    models:\n      draft:\n        provider: claude\n        model: sonnet\n    claude:\n");
		try (ConfigurableApplicationContext context = start(content)) {
			LlmSettings llm = context.getBean(LlmSettings.class);

			assertThat(llm.gemini().enabled()).isTrue();
			assertThat(llm.toString()).doesNotContain("hidden");
			assertThat(llm.models().pinned(LlmTask.DRAFT))
				.contains(new LlmSettings.Model(LlmProvider.CLAUDE, "sonnet"));
		}
	}

	@Test
	void secretsAreNeverPrinted(CapturedOutput output) throws IOException {
		assertDoesNotStart(filledIn().replace(TOKEN, "short-secret-token"));

		assertThat(output).contains("jobhunt.login.run-trigger-token").doesNotContain("short-secret-token");
		assertThat(new LoginSettings("a@example.com", "id", "hidden1", "hidden2").toString()).doesNotContain("hidden");
		assertThat(new DatabaseSettings("jdbc:postgresql://x", "u", "hidden", null).toString())
			.doesNotContain("hidden");
	}

	@Test
	void aMissingFileIsExplained(CapturedOutput output) {
		assertThatThrownBy(() -> start(folder.resolve("missing.yaml"), SettingsOnly.class)).isNotNull();

		assertThat(output).contains("The settings file was not found").contains("settings.example.yaml");
	}

	/** The database and the login must not fail first and hide the real problem. */
	@Test
	void theWholeAppReportsTheSettingsFirst(CapturedOutput output) throws IOException {
		Path file = Files.writeString(folder.resolve("settings.yaml"), Files.readString(EXAMPLE));

		assertThatThrownBy(() -> new SpringApplicationBuilder(JobHuntAgentAppApplication.class)
			.properties("spring.config.location=classpath:/application.yml")
			.run("--JOBHUNT_SETTINGS_FILE=" + file.toUri().getPath(), "--server.port=0")).isNotNull();

		assertThat(output).contains("The settings cannot be used");
	}

	private static String filledIn() throws IOException {
		return Files.readString(EXAMPLE)
			.replace("\r\n", "\n")
			.replace("run-trigger-token: change-me", "run-trigger-token: " + TOKEN)
			.replace(": change-me", ": filled-in");
	}

	private void assertDoesNotStart(String content) {
		assertThatThrownBy(() -> start(content)).isNotNull();
	}

	private ConfigurableApplicationContext start(String content) throws IOException {
		return start(Files.writeString(folder.resolve("settings.yaml"), content), SettingsOnly.class);
	}

	/** Only the main application.yml: the one of the tests would override the file. */
	private static ConfigurableApplicationContext start(Path file, Class<?> app) {
		SpringApplication application = new SpringApplicationBuilder(app).web(WebApplicationType.NONE)
			.properties("spring.config.location=classpath:/application.yml")
			.build();
		return application.run("--JOBHUNT_SETTINGS_FILE=" + file.toUri().getPath());
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(JobHuntSettings.class)
	@ImportAutoConfiguration(ValidationAutoConfiguration.class)
	@Import(SettingsConfig.class)
	static class SettingsOnly {

	}

}
