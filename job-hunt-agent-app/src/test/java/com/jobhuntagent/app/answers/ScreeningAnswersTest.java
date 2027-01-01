package com.jobhuntagent.app.answers;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import com.jobhuntagent.app.answers.ScreeningAnswers.Known;
import com.jobhuntagent.app.answers.ScreeningAnswers.Unknown;
import com.jobhuntagent.app.profile.SkillNames;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** With the answers of the sample file. */
class ScreeningAnswersTest {

	private static final SkillNames SKILLS = new SkillNames(List.of("Java", "Kafka"),
			Map.of("java", List.of("Java", "Core Java", "Java 21"), "kafka", List.of("Kafka", "Apache Kafka")));

	private final ScreeningAnswers answers = new ScreeningAnswers(
			CandidateAnswersLoader.load(CandidateAnswersLoaderTest.SAMPLE), SKILLS);

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			What is your notice period?                                    | Immediate
			How soon can you join?                                         | Immediate
			Current CTC                                                    | Happy to discuss
			What is your expected salary?                                  | As per market standards
			Are you willing to relocate to Pune?                           | Yes
			Are you comfortable working in night shifts?                   | No
			Will you require visa sponsorship to work in India?            | No
			Current Location                                               | Pune
			LinkedIn profile URL                                           | https://www.linkedin.com/in/example
			How many years of experience do you have in Java?              | 12
			How many years of experience do you have with Spring Boot?     | 7
			How many years of experience do you have with Spring?          | 10
			How many years of work experience do you have with Kubernetes? | 5
			How many years of experience do you have in Java and Kafka?    | 4
			Total years of experience                                      | 12
			How many years of experience do you have in Apache Kafka?      | 4
			What is your total work experience?                            | 12
			Do you have experience with Kafka?                             | Yes
			Do you have 10+ years of experience in Java?                   | Yes
			Do you have at least 8 years of experience in Spring Boot?     | No
			Do you have more than 12 years of experience in Java?          | No
			Do you have banking domain experience?                         | Yes
			Are you open to hybrid work?                                   | Yes
			Are you currently employed?                                    | No
			""")
	void answersWhatTheFileSays(String question, String answer) {
		assertThat(answers.answer(ScreeningQuestion.text(question))).isEqualTo(new Known(answer));
	}

	@ParameterizedTest
	@ValueSource(strings = { "How many years of experience do you have in Python?",
			"How many years of experience do you have in Java and Python?",
			"How many years of experience do you have in JavaScript?",
			"Do you have 5 years of experience in banking?", "Do you have experience managing vendors?",
			"Is your notice period negotiable?", "Are you not willing to relocate?",
			"What is your notice period and expected CTC?", "What is your date of birth?",
			"What is your biggest achievement?", "Are you open to working from office?",
			"Do you have your own business?", "Is Java your total experience?",
			"How many years of experience do you have in Java 21?", "What is your favourite colour?",
			"Are you authorized to work in the US?", "Do you know anyone who works here?" })
	void everythingElseIsLeftToTheUser(String question) {
		assertThat(answers.answer(ScreeningQuestion.text(question))).isInstanceOf(Unknown.class);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			Notice period                         | 15 days or less; 1 month; 2 months       | 15 days or less
			Notice period                         | Immediate; 15 days; 1 month              | Immediate
			What is your Notice Period?           | Available now; 1 week; 1.5 month         | Available now
			Years of experience in Java           | 0-5 years; 5-10 years; 10-15 years       | 10-15 years
			How many years of experience in Kafka | Less than 3; 3 to 5; More than 5         | 3 to 5
			Are you willing to relocate?          | YES; NO                                  | YES
			Are you willing to relocate?          | Yes, immediately; Yes, later; No         |
			Total experience                      | 5+; 10+                                  |
			Gender                                | Male; Female; Prefer not to say          | Prefer not to say
			Gender                                | Male; Female                             |
			""")
	void aChoiceIsOneOfTheOptionsOrNothing(String question, String options, String answer) {
		ScreeningAnswers.Answer actual = answers
			.answer(ScreeningQuestion.choice(question, Arrays.asList(options.split("; "))));

		if (answer == null) {
			assertThat(actual).isInstanceOf(Unknown.class);
		}
		else {
			assertThat(actual).isEqualTo(new Known(answer));
		}
	}

	@Test
	void aNumberFieldGetsOnlyANumber() {
		assertThat(answers.answer(ScreeningQuestion.number("Notice period in days"))).isEqualTo(new Known("0"));
		assertThat(answers.answer(ScreeningQuestion.number("Years of experience in Java"))).isEqualTo(new Known("12"));
		assertThat(answers.answer(ScreeningQuestion.number("Current CTC"))).isInstanceOf(Unknown.class);
		assertThat(answers.answer(ScreeningQuestion.number("Do you have experience with Java?")))
			.isInstanceOf(Unknown.class);
	}

	@Test
	void aForbiddenClaimIsNeverMade() {
		CandidateAnswers claiming = new CandidateAnswers(Map.of("standard_answers.summary_pitch",
				List.of("I run my own business."), "work.currently_employed", List.of("Yes"), "rules.never_claim",
				List.of("own business", "currently employed")), Map.of());
		ScreeningAnswers careful = new ScreeningAnswers(claiming, SKILLS);

		assertThat(careful.answer(ScreeningQuestion.text("Tell us about yourself"))).isInstanceOf(Unknown.class);
		assertThat(careful.answer(ScreeningQuestion.text("Are you currently employed?"))).isInstanceOf(Unknown.class);
	}

	@Test
	void withoutTheFileNothingIsAnswered() {
		assertThat(new ScreeningAnswers(CandidateAnswers.NONE, SKILLS).answer(ScreeningQuestion.text("Current CTC")))
			.isInstanceOf(Unknown.class);
	}

}
