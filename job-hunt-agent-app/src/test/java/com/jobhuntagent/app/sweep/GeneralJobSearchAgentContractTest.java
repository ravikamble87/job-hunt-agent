package com.jobhuntagent.app.sweep;

import java.util.List;

import com.jobhuntagent.app.settings.PortalSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class GeneralJobSearchAgentContractTest extends PortalJobSearchAgentContractTest {

	private static final String DATA = "<script type='application/ld+json'>%s</script>";

	private static final String POSTING = """
			{"@context": "https://schema.org", "@type": "JobPosting", "title": "Java Lead", "description": "<p>Kafka and <b>Java</b></p>",
			 "skills": ["Java"], "hiringOrganization": {"@type": "Organization", "name": "Globex"},
			 "jobLocation": [{"address": {"addressLocality": "Pune"}}, {"address": {"addressLocality": "Hyderabad"}}]}""";

	@Override
	PortalJobSearchAgent agent() {
		return new GeneralJobSearchAgent(GeneralApplierTest.portal(new PortalSettings.Apply("Apply", "sent", "Applied")),
				JsonMapper.shared());
	}

	@Override
	String results() {
		return "<a href='https://alpha.example.com/jobs'></a><a href='https://alpha.example.com/job/java-lead-12345?from=list'><h3>Java Lead</h3>"
				+ "<p>Globex</p></a><a href='https://alpha.example.com/job/java-lead-12345#apply'>Apply</a>"
				+ "<a href='https://alpha.example.com/job/architect-67890'>Architect</a>";
	}

	@Override
	String jobPage() {
		return DATA.formatted("{\"@graph\": [{\"@type\": \"WebSite\"}, " + POSTING + "]}") + "<button>Apply</button>";
	}

	@Test
	void thePageOfTheJobKnowsMoreThanTheList() throws Exception {
		PageTab tab = new PageTab(results());
		FoundJob job = agent().search(tab, PORTAL, "Java Lead").getFirst();
		assertThat(tab.lastUrl).isEqualTo("https://alpha.example.com/search?q=java%20lead");
		assertThat(job.company()).isEqualTo(FoundJob.UNKNOWN_COMPANY);

		FoundJob full = job.with(agent().read(new PageTab(jobPage()), job).orElseThrow());

		assertThat(full).extracting(FoundJob::title, FoundJob::company, FoundJob::location)
			.containsExactly("Java Lead", "Globex", "Pune, Hyderabad");
	}

	@Test
	void withoutADescribedWayToApplyTheUserDoesIt() throws Exception {
		FoundJob job = agent().search(new PageTab(results()), PORTAL, "Java Lead").getFirst();
		PortalJobSearchAgent readOnly = new GeneralJobSearchAgent(GeneralApplierTest.portal(null), JsonMapper.shared());

		assertThat(readOnly.read(new PageTab(jobPage()), job).orElseThrow().applyHere()).isFalse();
		assertThat(agent().read(new PageTab(DATA.formatted(POSTING) + "<a>Apply on company site</a>"), job).orElseThrow().applyHere())
			.isFalse();
		assertThat(agent().read(new PageTab(DATA.formatted("{broken")), job)).isEmpty();
	}

	@Test
	void ownCodeComesFirst() {
		PortalJobSearchAgent own = agent();
		assertThat(GeneralJobSearchAgent.withGeneral(List.of(own), List.of(GeneralApplierTest.portal(null)), JsonMapper.shared()))
			.containsExactly(own);
		assertThat(GeneralJobSearchAgent.withGeneral(List.of(), List.of(GeneralApplierTest.portal(null)), JsonMapper.shared()))
			.hasSize(1);
	}

	@ParameterizedTest
	@CsvSource({ "https://a.example.com/job/java-lead-12345, 12345", "https://a.example.com/j/lead-1234567?ref=99999, 1234567",
			"https://a.example.com/viewjob?jk=0a1b2c3d4e, 0a1b2c3d4e" })
	void theNumberInTheAddressIsTheId(String url, String id) {
		assertThat(GeneralJobSearchAgent.id(url)).isEqualTo(id);
	}

}
