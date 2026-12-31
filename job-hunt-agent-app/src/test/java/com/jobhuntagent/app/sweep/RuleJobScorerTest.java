package com.jobhuntagent.app.sweep;

import java.util.List;

import com.jobhuntagent.domain.ScoredBy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class RuleJobScorerTest extends JobMatchScorerContractTest {

	private final RuleJobScorer scorer = new RuleJobScorer(SETTINGS, SKILLS);

	@Override
	JobMatchScorer scorer() {
		return scorer;
	}

	@Test
	void theReasonsExplainThePoints() {
		JobScore score = scorer.score(job("Java Lead", "15-20 Yrs", "Java with k8s"), EVENTS);

		assertThat(score).isEqualTo(new JobScore(3, List.of("+3 level: Lead", "+1 core skills: Java",
				"+1 platform: Kubernetes", "-2 asks for 15-20 Yrs of experience"), ScoredBy.RULES));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			JavaScript Lead | leading banking teams      | 3
			Sales Lead      | Kafka for a banking GCC    | 3
			Java Lead       | C++                        | 5
			Java Lead       | C                          | 4
			Java Developer  | Lead a team                | 1
			Java Lead       | Spring Boot                | 5
			""")
	void onlyWholeWordsCount(String title, String description, int points) {
		assertThat(scorer.score(job(title, null, description), EVENTS).points()).isEqualTo(points);
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			10-15 Yrs      | 10
			12 - 18 years  | 10
			13 to 20 years | 9
			6-10 Yrs       | 9
			3-8 Yrs        | 8
			15+ years      | 8
			2-5 Yrs        | 7
			8+ years       | 10
			Not disclosed  | 10
			""")
	void experienceOutsideOfTheRangeCostsPoints(String experience, int points) {
		assertThat(scorer.score(job("Java Lead", experience, PERFECT), EVENTS).points()).isEqualTo(points);
	}

}
