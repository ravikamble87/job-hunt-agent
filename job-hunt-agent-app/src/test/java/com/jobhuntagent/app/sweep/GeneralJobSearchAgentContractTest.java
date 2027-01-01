package com.jobhuntagent.app.sweep;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.settings.PortalSettings;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.core.io.FileSystemResource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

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
	void aPageThatWasNotUnderstoodIsKept() throws Exception {
		PageTab noList = new PageTab("<p>All new!</p>");
		assertThatExceptionOfType(AgentStoppedException.class).isThrownBy(() -> agent().search(noList, PORTAL, "Java Lead"));
		assertThat(noList.kept).isTrue();

		FoundJob job = agent().search(new PageTab(results()), PORTAL, "Java Lead").getFirst();
		PageTab noJob = new PageTab("<p>Hello</p>");
		assertThat(agent().read(noJob, job)).isEmpty();
		assertThat(noJob.kept).isTrue();
	}

	/** The links of the three sites on 2027-01-01 that are no jobs must not come back. */
	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			cutshort  | /job/Technical-Lead-Globex-CtBU419k        | /jobs/startup-jobs /jobs?search=java&page=2 /company/jobs-at-globex-18-bqIU7rfZ
			instahyre | /job-371839-java-lead-at-globex-pune/      | /jobs-in-pune/ /jobs-in-delhi-ncr/
			wellfound | /jobs/2921538-java-lead                    | /jobs /jobs/home /jobs/applications /jobs/messages
			""")
	void onlyLinksToJobsAreTaken(String portal, String job, String others) throws Exception {
		YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
		yaml.setResources(new FileSystemResource("../private.example/config/portals.yaml"));
		Properties all = yaml.getObject();
		String entry = all.stringPropertyNames().stream().filter(key -> key.endsWith(".name") && all.getProperty(key).equals(portal))
			.findFirst().orElseThrow().replace(".name", "");
		String selector = all.getProperty(entry + ".jobLink");

		Document page = Jsoup.parse(Stream.concat(Stream.of(job), Stream.of(others.split(" ")))
			.map(link -> "<a href='" + link + "'>x</a>").collect(Collectors.joining()));

		assertThat(page.select(selector).eachAttr("href")).containsExactly(job);
	}

	/** Weekday ignores search words without an account, but its filter for a skill is public. */
	@Test
	void weekdayIsSearchedBySkill() throws Exception {
		YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
		yaml.setResources(new FileSystemResource("../private.example/config/portals.yaml"));
		PortalSettings weekday = new Binder(new MapConfigurationPropertySource(yaml.getObject()))
			.bind("jobhunt.portals", Bindable.listOf(PortalSettings.class)).get().stream()
			.filter(portal -> portal.name().equals("weekday")).findFirst().orElseThrow();
		PageTab tab = new PageTab("""
				<a href='/'>Home</a><a href='https://www.weekday.works/go/day'>Day</a>
				<h3><a href='/globex-java-lead-hsrv'>Java Lead</a></h3><h3><a href='https://elsewhere.example.com/'>News</a></h3>""");

		List<FoundJob> jobs = new GeneralJobSearchAgent(weekday, JsonMapper.shared()).search(tab, weekday.url(),
				weekday.searchQueries().getFirst());

		assertThat(URLDecoder.decode(tab.lastUrl, StandardCharsets.UTF_8))
			.isEqualTo("https://jobs.weekday.works/?filters={\"locations\":[\"India\"],\"skills\":[\"java\"]}");
		assertThat(jobs).extracting(FoundJob::title).containsExactly("Java Lead");
	}

	@Test
	void aCityWrittenAsARegionIsRead() throws Exception {
		FoundJob job = agent().search(new PageTab(results()), PORTAL, "Java Lead").getFirst();
		String page = DATA.formatted(POSTING.replaceFirst("addressLocality", "addressRegion"));

		assertThat(agent().read(new PageTab(page), job).orElseThrow().location()).isEqualTo("Pune, Hyderabad");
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
