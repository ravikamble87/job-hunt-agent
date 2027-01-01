package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentStoppedException;
import java.util.List;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** What every {@link PortalJobSearchAgent} has to do. The pages are invented, but built like the real ones. */
abstract class PortalJobSearchAgentContractTest {

	static final String PORTAL = "https://www.portal.example.com";

	abstract PortalJobSearchAgent agent();

	/** A page with at least two jobs, the first one with an id, link, title and company. */
	abstract String results();

	/** The page of a job that can be applied to on the portal. */
	abstract String jobPage();

	@Test
	void everyJobCanBeFoundAgain() throws Exception {
		List<FoundJob> jobs = agent().search(new PageTab(results()), PORTAL, "Java Lead");

		assertThat(jobs).hasSizeGreaterThanOrEqualTo(2).allSatisfy(job -> {
			assertThat(job.portal()).isEqualTo(agent().portal());
			assertThat(job.externalId()).isNotBlank();
			assertThat(job.url()).startsWith("https://");
			assertThat(job.title()).isNotBlank();
			assertThat(job.company()).isNotBlank();
		});
		assertThat(jobs).extracting(FoundJob::externalId).doesNotHaveDuplicates();
	}

	@Test
	void anUnknownLayoutIsAReasonToStopAndNotAnEmptyDay() {
		assertThatExceptionOfType(AgentStoppedException.class)
			.isThrownBy(() -> agent().search(new PageTab("<p>All new!</p>"), PORTAL, "Java Lead"));
	}

	@Test
	void readsTheWholeJob() throws Exception {
		FoundJob job = agent().search(new PageTab(results()), PORTAL, "Java Lead").getFirst();

		assertThat(agent().read(new PageTab(jobPage()), job)).hasValueSatisfying(details -> {
			assertThat(details.description()).contains("Kafka").doesNotContain("<");
			assertThat(details.applyHere()).isTrue();
			assertThat(details.applyMethod()).isNotNull();
		});
		assertThat(agent().read(new PageTab("<p>This job is closed</p>"), job)).isEmpty();
	}

	/** Shows the same page for every address. */
	static class PageTab implements PortalTab {

		private final String html;

		String lastUrl;

		boolean kept;

		PageTab(String html) {
			this.html = html;
		}

		@Override
		public LoadedPage load(String url, String expected) {
			lastUrl = url;
			return new LoadedPage(url, html, !Jsoup.parse(html).select(expected).isEmpty());
		}

		@Override
		public LoadedPage scroll() {
			throw new UnsupportedOperationException();
		}

		@Override
		public void keepPage() {
			kept = true;
		}

		@Override
		public void close() {
		}

	}

}
