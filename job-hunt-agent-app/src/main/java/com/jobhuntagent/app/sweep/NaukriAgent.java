package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentStoppedException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.jobhuntagent.app.settings.ScoringSettings;
import com.jobhuntagent.app.sweep.PortalTab.LoadedPage;
import com.jobhuntagent.domain.ApplyMethod;
import com.jobhuntagent.domain.PosterType;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.stereotype.Component;

/** Naukri. Works without a sign-in. */
@Component
class NaukriAgent implements PortalJobSearchAgent {

	private static final int MAX_AGE_DAYS = 3;

	static final String CARD = "[data-job-id]";

	/** The page describes the job for search engines, in a format that changes far less than its layout. */
	static final String JOB_DATA = "script[type='application/ld+json']";

	private final JsonMapper jsonMapper;

	private final int experienceYears;

	NaukriAgent(JsonMapper jsonMapper, ScoringSettings settings) {
		this.jsonMapper = jsonMapper;
		this.experienceYears = settings.experienceYears();
	}

	@Override
	public String portal() {
		return "naukri";
	}

	@Override
	public List<FoundJob> search(PortalTab tab, String portalUrl, String query)
			throws AgentStoppedException, InterruptedException {
		String words = query.toLowerCase(Locale.ROOT).strip();
		String url = portalUrl + "/" + words.replaceAll("[^a-z0-9]+", "-") + "-jobs?k="
				+ URLEncoder.encode(words, StandardCharsets.UTF_8) + "&experience=" + experienceYears + "&jobAge="
				+ MAX_AGE_DAYS;
		LoadedPage page = tab.load(url, CARD);
		// For a search without a match, Naukri shows other jobs. So no card at all means a new layout.
		if (!page.complete()) {
			throw new AgentStoppedException("The page with the results looks different than expected.");
		}
		List<FoundJob> jobs = new ArrayList<>();
		for (Element card : Jsoup.parse(page.html(), page.url()).select(CARD)) {
			Element title = card.selectFirst("a.title");
			Element company = card.selectFirst("a.comp-name");
			if (title == null || company == null || title.absUrl("href").isEmpty()) {
				continue;
			}
			// Enough for a first score, until the page of the job is read.
			String summary = text(card, ".job-desc") + "\n" + String.join(", ", card.select(".tags-gt li").eachText());
			jobs.add(new FoundJob(portal(), card.attr("data-job-id"), title.absUrl("href"), title.text(), company.text(),
					text(card, ".locWdth"), text(card, ".expwdth"), summary.strip(),
					(card.selectFirst(".client-company-name") != null) ? PosterType.AGENCY : PosterType.UNKNOWN, null));
		}
		if (jobs.isEmpty()) {
			throw new AgentStoppedException("The list of results looks different than expected.");
		}
		return jobs;
	}

	@Override
	public Optional<JobDetails> read(PortalTab tab, FoundJob job) throws AgentStoppedException, InterruptedException {
		Document page = Jsoup.parse(tab.load(job.url(), JOB_DATA).html());
		for (Element script : page.select(JOB_DATA)) {
			JsonNode data = parse(script.data());
			if (!data.path("@type").asString("").equals("JobPosting")) {
				continue;
			}
			// Naukri shows one of the two buttons, with or without a sign-in.
			boolean elsewhere = page.selectFirst("#company-site-button") != null;
			boolean here = page.selectFirst("#apply-button") != null;
			return Optional.of(new JobDetails(description(data), elsewhere ? Boolean.FALSE : here ? Boolean.TRUE : null,
					(here && !elsewhere) ? ApplyMethod.QUICK : null));
		}
		return Optional.empty();
	}

	private static String description(JsonNode data) {
		List<String> skills = new ArrayList<>();
		data.path("skills").forEach(skill -> skills.add(skill.asString("")));
		return Jsoup.parse(data.path("description").asString("")).wholeText().strip() + "\n\nSkills: "
				+ String.join(", ", skills) + "\nIndustry: " + data.path("industry").asString("not stated");
	}

	private JsonNode parse(String json) {
		try {
			return jsonMapper.readTree(json);
		}
		catch (JacksonException ex) {
			return jsonMapper.createObjectNode();
		}
	}

	private static String text(Element card, String selector) {
		return card.select(selector).text().strip();
	}

}
