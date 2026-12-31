package com.jobhuntagent.app.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.jobhuntagent.app.JobHuntAgentAppApplication;
import com.jobhuntagent.domain.ApplyMode;
import com.jobhuntagent.domain.LlmProvider;
import com.jobhuntagent.domain.LlmTask;
import com.jobhuntagent.domain.Phase;
import com.jobhuntagent.domain.WorkMode;
import org.junit.jupiter.api.BeforeEach;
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

/** Starts with real settings files: the example, filled in and then changed in one place. */
@ExtendWith(OutputCaptureExtension.class)
class SettingsStartupTest {

	private static final Path EXAMPLE = Path.of("../private.example/config");

	private static final String TOKEN = "test-token-test-token-test-token";

	private static final List<String> FILES = List.of("settings.yaml", "portals.yaml", "secrets.yaml");

	@TempDir
	private Path folder;

	@BeforeEach
	void copyTheExample() throws IOException {
		for (String file : FILES) {
			write(file, read(EXAMPLE.resolve(file)));
		}
		change("runTriggerToken: change-me", "runTriggerToken: " + TOKEN);
		change(": change-me", ": filled-in");
	}

	@Test
	void theExampleShowsTheDefaults() throws IOException {
		JobHuntSettings example;
		try (ConfigurableApplicationContext context = start()) {
			example = context.getBean(JobHuntSettings.class);
		}
		// Only what has no default.
		write("settings.yaml", "jobhunt:\n  applicationEmail: you@example.com\n");
		write("secrets.yaml", """
				jobhunt:
				  login: {googleClientId: filled-in, googleClientSecret: filled-in, runTriggerToken: %s}
				  database: {password: filled-in, testUrl: "jdbc:postgresql://localhost:5432/jobhuntagent_test"}
				""".formatted(TOKEN));

		try (ConfigurableApplicationContext context = start()) {
			assertThat(context.getBean(JobHuntSettings.class)).isEqualTo(example);
		}
		assertThat(example.apply()).isEqualTo(new JobHuntSettings.Apply(ApplyMode.APPROVE_FIRST, 8, 10, 100, 10));
		assertThat(example.login().allowedEmail()).isEqualTo("you@example.com");
		assertThat(example.run()).isEqualTo(new JobHuntSettings.Run(true, 60, 4));
		assertThat(example.phases().minutes()).containsEntry(Phase.PORTALS, 30)
			.containsEntry(Phase.CLOSE_AND_EXPORT, 5)
			.doesNotContainKey(Phase.CONTACTS_AND_ACTIONS);
		assertThat(example.relevance().workModes()).containsExactly(WorkMode.values());
		assertThat(example.models().pinned().forTask(LlmTask.DRAFT)).isEmpty();
		assertThat(example.portals()).hasSize(10);
		assertThat(example.paths().trackerFile()).isAbsolute()
			.endsWithRaw(Path.of("private/input/trackers/Job_Search_Tracker.xlsx"));
	}

	@Test
	void anUntouchedExampleIsRejectedWithAllItsProblems(CapturedOutput output) throws IOException {
		write("secrets.yaml", read(EXAMPLE.resolve("secrets.yaml")));

		assertDoesNotStart();
		assertThat(output).contains("jobhunt.login.googleClientId still has the value of the example file")
			.contains("jobhunt.login.runTriggerToken must have at least 32 characters")
			.contains("jobhunt.database.password still has the value of the example file")
			.contains("Fix them in private/config");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			minMatchScore: 8                | minMatchScore: 11              | jobhunt.apply.minMatchScore must be less than
			minMatchScore: 8                | minMatchScore: high            | jobhunt.apply.minMatchScore has a value of the wrong type
			minMatchScore: 8                | minMatchScor: 8                | is not a known setting
			totalDailyCap: 100              | totalDailyCap: -1              | jobhunt.apply.totalDailyCap must be greater than
			mode: APPROVE_FIRST             | mode: ALWAYS                   | jobhunt.apply.mode has a value of the wrong type
			maxParallelPortals: 4           | maxParallelPortals: 0          | jobhunt.run.maxParallelPortals must be greater than
			connectionNoteMaxChars: 250     | connectionNoteMaxChars: 400    | jobhunt.linkedin.connectionNoteMaxChars must be less than
			maxDelaySeconds: 120            | maxDelaySeconds: 2             | must not have a minDelaySeconds above
			sendUntil: "18:00"              | sendUntil: "08:00"             | must have a sendFrom before its sendUntil
			verifierModel: "llama3.1:8b"    | verifierModel: "qwen2.5:7b"    | must have a verifierModel other than its primaryModel
			points: 3, titleOnly            | points: 4, titleOnly           | must have criteria whose points add up to 10
			name: foundit                   | name: naukri                   | must list each portal only once
			name: foundit                   | name: Found It                 | must be lower-case letters
			"https://www.foundit.in"        | "foundit.in"                   | must start with https://
			results?query={query}           | results                        | contain {query}
			jobhuntagent_test               | jobhuntagent                   | jobhunt.database.testUrl must name a database that ends in _test
			applyMethods: [EASY_APPLY]}     | applyMethods: [BULK]}          | must have EASY_APPLY as the only apply method of LinkedIn
			""")
	void aMistakeIsNamed(String original, String replacement, String message, CapturedOutput output)
			throws IOException {
		change(original, replacement);

		assertDoesNotStart();
		assertThat(output).contains(message);
	}

	@Test
	void aPortalCanDifferFromTheGeneralLimit() throws IOException {
		change("name: naukri,", "name: naukri, dailyCap: 3,");

		try (ConfigurableApplicationContext context = start()) {
			JobHuntSettings settings = context.getBean(JobHuntSettings.class);
			assertThat(settings.portals()).extracting(portal -> portal.dailyLimit(settings.apply())).startsWith(3, 10);
		}
	}

	@Test
	void aModelCanBePinnedAndGeminiTurnedOn(CapturedOutput output) throws IOException {
		change("enabled: false\n      model: gemini", "enabled: true\n      model: gemini");
		assertDoesNotStart();
		assertThat(output).contains("needs an apiKey in secrets.yaml");

		change("  # models:\n  #   gemini:\n  #     apiKey: filled-in", "  models:\n    gemini:\n      apiKey: hidden");
		change("    # pinned:\n    #   draft: {provider: claude, model: sonnet}",
				"    pinned:\n      draft: {provider: gemini, model: some-model}");
		try (ConfigurableApplicationContext context = start()) {
			LlmSettings models = context.getBean(LlmSettings.class);
			assertThat(models.gemini().enabled()).isTrue();
			assertThat(models.toString()).doesNotContain("hidden");
			assertThat(models.pinned().forTask(LlmTask.DRAFT))
				.contains(new LlmSettings.Model(LlmProvider.GEMINI, "some-model"));
		}
	}

	@Test
	void secretsAreNeverPrinted(CapturedOutput output) throws IOException {
		change(TOKEN, "short-secret-token");

		assertDoesNotStart();
		assertThat(output).contains("jobhunt.login.runTriggerToken").doesNotContain("short-secret-token");
		assertThat(new LoginSettings("a@example.com", "id", "hidden1", "hidden2").toString()).doesNotContain("hidden");
		assertThat(new DatabaseSettings("jdbc:postgresql://x", "u", "hidden", null).toString())
			.doesNotContain("hidden");
	}

	@Test
	void aMissingFileIsExplained(CapturedOutput output) throws IOException {
		Files.delete(folder.resolve("portals.yaml"));

		assertDoesNotStart();
		assertThat(output).contains("A settings file was not found").contains("private.example");
	}

	/** The database and the login must not fail first and hide the real problem. */
	@Test
	void theWholeAppReportsTheSettingsFirst(CapturedOutput output) throws IOException {
		write("secrets.yaml", read(EXAMPLE.resolve("secrets.yaml")));

		assertThatThrownBy(() -> new SpringApplicationBuilder(JobHuntAgentAppApplication.class)
			.properties("spring.config.location=classpath:/application.yml")
			.run("--JOBHUNT_CONFIG_DIR=" + folder.toUri().getPath(), "--server.port=0")).isNotNull();
		assertThat(output).contains("The settings cannot be used");
	}

	private static String read(Path file) throws IOException {
		return Files.readString(file).replace("\r\n", "\n");
	}

	private void write(String file, String content) throws IOException {
		Files.writeString(folder.resolve(file), content);
	}

	/** Everywhere in all three files; at least once. */
	private void change(String original, String replacement) throws IOException {
		boolean found = false;
		for (String file : FILES) {
			String content = read(folder.resolve(file));
			found |= content.contains(original);
			write(file, content.replace(original, replacement));
		}
		assertThat(found).as(original).isTrue();
	}

	private void assertDoesNotStart() {
		assertThatThrownBy(this::start).isNotNull();
	}

	/** Only the main application.yml: the one of the tests would override the files. */
	private ConfigurableApplicationContext start() {
		SpringApplication application = new SpringApplicationBuilder(SettingsOnly.class).web(WebApplicationType.NONE)
			.properties("spring.config.location=classpath:/application.yml")
			.build();
		return application.run("--JOBHUNT_CONFIG_DIR=" + folder.toUri().getPath());
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(JobHuntSettings.class)
	@ImportAutoConfiguration(ValidationAutoConfiguration.class)
	@Import(SettingsConfig.class)
	static class SettingsOnly {

	}

}
