package com.jobhuntagent.app.sweep;

import com.jobhuntagent.domain.ApplyMethod;
import com.jobhuntagent.domain.PosterType;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class NaukriAgentContractTest extends PortalJobSearchAgentContractTest {

	private static final String RESULTS = """
			<div class="srp-jobtuple-wrapper" data-job-id="101"><h2><a class="title " href="/job-listings-java-lead-101">Java Lead</a></h2>
			<a class=" comp-name mw-25" href="/globex">Globex</a><span class="expwdth">10-15 Yrs</span>
			<span class="locWdth">Pune, Mumbai</span><span class="job-desc ni-x">Build services &amp; more</span>
			<ul class="tags-gt "><li>Java</li><li>Kafka</li></ul></div>
			<div class="srp-jobtuple-wrapper" data-job-id="102"><h2><a class="title " href="/job-listings-architect-102">Architect</a></h2>
			<a class=" comp-name " href="/initech">Initech</a><div class="client-company-name"><a>Posted by Hooli Staffing</a></div></div>
			<div class="srp-jobtuple-wrapper" data-job-id="103"><p>An advertisement</p></div>
			""";

	private static final String JOB = """
			<script type="application/ld+json">{"@type": "BreadcrumbList"}</script>
			<script type="application/ld+json">not JSON</script>
			<script type="application/ld+json">{"@type": "JobPosting", "description": "<p>Lead the team.</p><ul><li>Java &amp; Kafka</li></ul>",
			"skills": ["Java", "AWS"], "industry": "Banking"}</script>
			<button id="%s">Apply</button>
			""";

	private final NaukriAgent agent = new NaukriAgent(JsonMapper.builder().build(), JobMatchScorerContractTest.SETTINGS);

	@Override
	PortalJobSearchAgent agent() {
		return agent;
	}

	@Override
	String results() {
		return RESULTS;
	}

	@Override
	String jobPage() {
		return JOB.formatted("apply-button");
	}

	@Test
	void readsTheListOfResults() throws Exception {
		PageTab tab = new PageTab(RESULTS);

		assertThat(agent.search(tab, PORTAL, "Java / Lead")).containsExactly(
				new FoundJob("naukri", "101", PORTAL + "/job-listings-java-lead-101", "Java Lead", "Globex", "Pune, Mumbai",
						"10-15 Yrs", "Build services & more\nJava, Kafka", PosterType.UNKNOWN, null),
				new FoundJob("naukri", "102", PORTAL + "/job-listings-architect-102", "Architect", "Initech", "", "", "",
						PosterType.AGENCY, null));
		assertThat(tab.lastUrl).isEqualTo(PORTAL + "/java-lead-jobs?k=java+%2F+lead&experience=12&jobAge=3");
	}

	@Test
	void theButtonTellsWhereToApply() throws Exception {
		FoundJob job = agent.search(new PageTab(RESULTS), PORTAL, "x").getFirst();

		assertThat(agent.read(new PageTab(JOB.formatted("apply-button")), job)).contains(
				new JobDetails("Lead the team.Java & Kafka\n\nSkills: Java, AWS\nIndustry: Banking", true, ApplyMethod.QUICK));
		assertThat(agent.read(new PageTab(JOB.formatted("company-site-button")), job)).get()
			.extracting(JobDetails::applyHere, JobDetails::applyMethod)
			.containsExactly(false, null);
		assertThat(agent.read(new PageTab(JOB.formatted("other")), job)).get().extracting(JobDetails::applyHere).isNull();
	}

}
