package com.jobhuntagent.app.sweep;

import java.util.List;
import java.util.Map;

import com.jobhuntagent.app.profile.SkillNames;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.ScoringSettings;
import com.jobhuntagent.app.settings.ScoringSettings.Criterion;
import com.jobhuntagent.domain.ApplyMethod;
import com.jobhuntagent.domain.PosterType;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;

/** What every {@link JobMatchScorer} has to do. */
abstract class JobMatchScorerContractTest {

	static final ScoringSettings SETTINGS = new ScoringSettings(12, 6, 8,
			List.of(new Criterion("level", 3, null, true, false, List.of("Lead", "Architect")),
					new Criterion("core skills", 2, 1, false, true, List.of("Java", "Spring", "Spring Boot")),
					new Criterion("platform", 2, 1, false, false, List.of("Kafka", "Kubernetes", "C++")),
					new Criterion("domain", 2, null, false, false, List.of("Banking")),
					new Criterion("product company", 1, null, false, false, List.of("GCC"))));

	static final SkillNames SKILLS = new SkillNames(List.of("Java", "Kubernetes"),
			Map.of("kubernetes", List.of("Kubernetes", "K8s")));

	static final RunEvents EVENTS = Mockito.mock();

	static final String PERFECT = "Java, Spring, Kafka and K8s for the banking GCC of Globex";

	abstract JobMatchScorer scorer();

	@Test
	void aPerfectJobScoresHigherThanAnUnrelatedOne() throws Exception {
		JobScore good = scorer().score(job("Java Lead", "10-15 Yrs", PERFECT), EVENTS);
		JobScore bad = scorer().score(job("Sales Executive", "0-2 Yrs", "Sell things"), EVENTS);

		assertThat(good.points()).isEqualTo(10);
		assertThat(bad.points()).isZero();
		assertThat(good.reasons()).isNotEmpty();
		assertThat(bad.reasons()).isNotEmpty();
	}

	@Test
	void missingTextIsNotAnError() throws Exception {
		assertThat(scorer().score(job("Java Lead", null, null), EVENTS).points()).isBetween(0, 10);
	}

	static FoundJob job(String title, String experience, String description) {
		return new FoundJob("alpha", "1", "https://example.com/1", title, "Globex", "Pune", experience, description,
				PosterType.COMPANY, ApplyMethod.QUICK);
	}

}
