package com.jobhuntagent.app.answers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class CandidateAnswersLoaderTest {

	static final Path SAMPLE = Path.of("../private.example/input/candidate-answers.yaml");

	@TempDir
	private Path folder;

	@Test
	void valuesStayAsTheyWereWritten() {
		CandidateAnswers answers = CandidateAnswersLoader.load(SAMPLE);

		assertThat(answers.value("work.currently_employed")).contains("No");
		assertThat(answers.value("identity.phone")).contains("+91 00000 00000");
		assertThat(answers.value("certifications.date")).contains("2025-01");
		assertThat(answers.value("identity.date_of_birth")).isEmpty();
		assertThat(answers.list("preferences.work_modes")).containsExactly("Remote", "Hybrid");
		assertThat(answers.skillYears()).containsEntry("Docker / Kubernetes", 5);
		assertThat(answers).hasToString("CandidateAnswers[" + answers.values().size() + " values]");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			notice_period: Immediate | notice_perid: SECRET       | work.notice_perid' is not a known key
			Java: 12                 | Java: SECRET               | work.skill_years.Java' has to be a whole number
			full_name: Alex Example  | full_name: [SECRET         | is not valid YAML
			current_state:           | current_city:              | is not valid YAML
			""")
	void aProblemIsNamedWithoutTheValue(String original, String replacement, String message) throws IOException {
		String content = Files.readString(SAMPLE);
		assertThat(content).contains(original);
		Path file = Files.writeString(folder.resolve("answers.yaml"), content.replace(original, replacement));

		assertThatExceptionOfType(InvalidAnswersException.class).isThrownBy(() -> CandidateAnswersLoader.load(file))
			.withMessageContaining(message)
			.withMessageNotContaining("SECRET");
	}

	@Test
	void aValueOfTheSettingsFillsOnlyAnEmptyOne() {
		CandidateAnswers answers = new CandidateAnswers(Map.of("a", List.of("mine")), Map.of()).withDefault("a", "other")
			.withDefault("b", "other");

		assertThat(answers.value("a")).contains("mine");
		assertThat(answers.value("b")).contains("other");
	}

}
