package com.jobhuntagent.app.linkedin;

import java.util.ArrayList;
import java.util.List;

import com.jobhuntagent.app.sweep.FoundJob;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** What every {@link LinkedInJobSearcher} has to do. */
abstract class LinkedInJobSearcherContractTest {

	/** The jobs it has saved. */
	final List<FoundJob> saved = new ArrayList<>();

	abstract LinkedInJobSearcher searcher();

	@Test
	void savesOnlyTheJobsOfTheCompanyThatFit() throws Exception {
		FakeLinkedIn linkedIn = new FakeLinkedIn()
			.with("/jobs/search/",
					FakeLinkedIn.JOB.formatted("1000001", "Java Lead", "Globex India Pvt Ltd", "Pune")
							+ FakeLinkedIn.JOB.formatted("1000002", "Java Lead", "Initech", "Pune")
							+ FakeLinkedIn.JOB.formatted("1000003", "Java Lead", "Globex", "London")
							+ FakeLinkedIn.JOB.formatted("1000004", "Designer", "Globex", "Pune"))
			.with("1000001", "<div id='job-details'>Java and Kafka</div>")
			.with("1000004", "<div id='job-details'>Figma</div>");

		int found;
		try (LinkedInBrowser.Visit visit = linkedIn.browser.read(linkedIn.progress)) {
			found = searcher().search(visit, "Globex", 1, linkedIn.progress);
		}

		assertThat(found).isEqualTo(1);
		assertThat(saved).extracting(FoundJob::externalId, FoundJob::company, FoundJob::description)
			.containsExactly(tuple("1000001", "Globex", "Java and Kafka"));
		// Before each page but the first, as long as the settings say.
		assertThat(linkedIn.pauses).hasSize(linkedIn.visited.size() - 1).allMatch(pause -> pause.toSeconds() >= 45 && pause.toSeconds() <= 120);
	}

	@Test
	void noResultIsNoProblem() throws Exception {
		FakeLinkedIn linkedIn = new FakeLinkedIn().with("/jobs/search/", "<div class='jobs-search-no-results-banner'>Nothing</div>");

		try (LinkedInBrowser.Visit visit = linkedIn.browser.read(linkedIn.progress)) {
			assertThat(searcher().search(visit, "Globex", 1, linkedIn.progress)).isZero();
		}
	}

}
