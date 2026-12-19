package com.jobhuntagent.app.profile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.List;

import com.jobhuntagent.app.profile.KeywordBank.Skill;
import com.jobhuntagent.app.profile.ProfileFacts.Position;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** Each invalid case is a copy of the sample files with one change. */
class ProfileLoaderTest {

	private static final Path SAMPLES = Path.of("../config-samples");

	private static final ValidatorFactory VALIDATOR_FACTORY = Validation.buildDefaultValidatorFactory();

	private final ProfileLoader loader = new ProfileLoader(VALIDATOR_FACTORY.getValidator());

	@TempDir
	private Path folder;

	@BeforeEach
	void copySamples() throws IOException {
		for (String file : List.of(ProfileLoader.FACTS_FILE, ProfileLoader.KEYWORDS_FILE)) {
			Files.copy(SAMPLES.resolve(file), folder.resolve(file));
		}
	}

	@AfterAll
	static void closeFactory() {
		VALIDATOR_FACTORY.close();
	}

	@Test
	void loadsTheSampleFiles() {
		CandidateProfile profile = loader.load(SAMPLES.toString());

		assertThat(profile.name()).isEqualTo("Alex Example");
		assertThat(profile.approvedTitles()).containsExactly("Technical Lead", "Principal Engineer");
		assertThat(profile.employers()).hasSize(2);
		assertThat(profile.employers().getFirst().positions()).containsExactly(
				new Position("Technical Lead", YearMonth.of(2021, 4), null),
				new Position("Senior Engineer", YearMonth.of(2018, 1), YearMonth.of(2021, 3)));
		assertThat(profile.proofPoints()).hasSize(2);
		assertThat(profile.skills()).contains(new Skill("Kafka", List.of("Apache Kafka")));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
			name: Alex Example      | name: ''                | name must not be blank
			name: Alex Example      | nme: Alex               | nme
			name: Alex Example      | name: No                | Boolean
			id: example-bank        | id: sample-soft         | employer id 'sample-soft' is used twice
			start: 2021-04          | start: April 2021       | April 2021
			start: 2021-04          | since: 2021-04          | since
			end: 2021-03            | end: 2017-03            | ends before it starts
			employer: example-bank  | employer: nowhere       | unknown employer 'nowhere'
			id: team-mentoring      | id: payments-latency    | 'payments-latency' is listed twice
			skills: [Java, Kafka]   | skills: [Java, COBOL]   | 'COBOL', which is not in keyword-bank.yaml
			skills: [Java, Kafka]   |                         | proofPoints[0].skills must not be null
			""")
	void rejectsInvalidFacts(String original, String replacement, String message) throws IOException {
		replace(ProfileLoader.FACTS_FILE, original, replacement == null ? "" : replacement);

		assertInvalid(message);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
			name: PostgreSQL          | name: ''                 | skills[2].name must not be blank
			synonyms: [Postgres]      | synonyms: [' ']          | must not be blank
			synonyms: [Postgres]      | synonyms: [KAFKA]        | 'KAFKA' is listed twice (under 'Kafka' and 'PostgreSQL')
			synonyms: [Postgres]      | synonyms: [2.0]          | Float
			synonyms: [Postgres]      | synonyms: [Postgres      | keyword-bank.yaml
			""")
	void rejectsAnInvalidKeywordBank(String original, String replacement, String message) throws IOException {
		replace(ProfileLoader.KEYWORDS_FILE, original, replacement);

		assertInvalid(message);
	}

	@Test
	void reportsAllProblemsAtOnce() throws IOException {
		replace(ProfileLoader.FACTS_FILE, "name: Alex Example", "name: ''");
		replace(ProfileLoader.KEYWORDS_FILE, "name: PostgreSQL", "name: ''");

		assertThatExceptionOfType(InvalidProfileException.class).isThrownBy(() -> loader.load(folder.toString()))
			.withMessageContaining("profile-facts.yaml: name must not be blank")
			.withMessageContaining("keyword-bank.yaml: skills[2].name must not be blank");
	}

	@Test
	void rejectsARepeatedKey() throws IOException {
		replace(ProfileLoader.FACTS_FILE, "name: Alex Example", "name: Alex Example\nname: Sam Sample");

		assertInvalid("duplicate key name");
	}

	@Test
	void rejectsAnEmptyFile() throws IOException {
		Files.writeString(folder.resolve(ProfileLoader.KEYWORDS_FILE), "# nothing yet\n");

		assertInvalid("keyword-bank.yaml: the file is empty");
	}

	@Test
	void rejectsAMissingFileAndAnUnsetFolder() throws IOException {
		Files.delete(folder.resolve(ProfileLoader.KEYWORDS_FILE));

		assertInvalid("File not found");
		assertThatExceptionOfType(InvalidProfileException.class).isThrownBy(() -> loader.load(""))
			.withMessageContaining("PROFILE_CONFIG_DIR is not set");
	}

	// Windows PowerShell 5 puts a byte-order mark in front of UTF-8 files.
	@Test
	void acceptsAByteOrderMark() throws IOException {
		Path file = folder.resolve(ProfileLoader.FACTS_FILE);
		Files.writeString(file, "\uFEFF" + Files.readString(file));

		assertThat(loader.load(folder.toString()).name()).isEqualTo("Alex Example");
	}

	private void assertInvalid(String message) {
		assertThatExceptionOfType(InvalidProfileException.class).isThrownBy(() -> loader.load(folder.toString()))
			.withMessageContaining(message);
	}

	/** Replaces the first match and fails if there is none, so a case cannot pass unchanged. */
	private void replace(String fileName, String original, String replacement) throws IOException {
		Path file = folder.resolve(fileName);
		String content = Files.readString(file);
		int index = content.indexOf(original);
		assertThat(index).as("'%s' in %s", original, fileName).isNotNegative();
		Files.writeString(file,
				content.substring(0, index) + replacement + content.substring(index + original.length()));
	}

}
