package com.jobhuntagent.app.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import com.jobhuntagent.app.JobHuntAgentAppApplication;
import com.jobhuntagent.domain.JobPortal;
import com.jobhuntagent.domain.LlmProvider;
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

			assertThat(settings.caps()).isEqualTo(new JobHuntSettings.Caps(10, 100, 5, 5));
			assertThat(settings.matching().minimumScore()).isEqualTo(8);
			assertThat(settings.llm().roles().fast())
				.isEqualTo(new LlmSettings.Model(LlmProvider.OLLAMA, "qwen2.5:7b"));
			assertThat(settings.portals()).extracting(JobHuntSettings.Portal::name)
				.containsExactly(JobPortal.values());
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
			minimum-score: 8          | minimum-score: 11         | jobhunt.matching.minimum-score must be less than
			minimum-score: 8          | minimum-score: high       | jobhunt.matching.minimum-score has a value of the wrong type
			minimum-score: 8          | minimum-scor: 8           | jobhunt.matching.minimum-scor is not a known setting
			applies-total: 100        | applies-total: -1         | jobhunt.caps.applies-total must be greater than
			auto-apply: false         | auto-apply: true          | must be false for LinkedIn
			name: foundit             | name: naukri              | must list each portal only once
			name: foundit             | name: monster             | jobhunt.portals[1].name has a value of the wrong type
			jobhuntagent_test         | jobhuntagent              | jobhunt.database.test-url must name a database that ends in _test
			provider: ollama          | provider: openai          | jobhunt.llm.roles.fast.provider has a value of the wrong type
			""")
	void aMistakeIsNamed(String original, String replacement, String message, CapturedOutput output)
			throws IOException {
		String content = filledIn();
		assertThat(content).contains(original);

		assertDoesNotStart(content.replaceFirst(original, replacement));

		assertThat(output).contains(message);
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
