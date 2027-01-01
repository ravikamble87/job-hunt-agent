package com.jobhuntagent.app.sweep;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.app.sweep.PortalTab.LoadedPage;
import com.jobhuntagent.domain.PosterType;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads any portal that is described in the settings. From the list it takes only the links to
 * jobs, because every portal builds its list differently. The page of a job is read from the
 * description that portals add for search engines (JobPosting of schema.org), which they
 * keep the same for years.
 */
class GeneralJobSearchAgent implements PortalJobSearchAgent {

	private static final String JOB_DATA = "script[type='application/ld+json']";

	private static final int MOST_JOBS = 60;

	/** A part of the address with a digit in it is the number of the job; the last one counts. */
	private static final Pattern ID = Pattern.compile("(?=[A-Za-z0-9]*\\d)[A-Za-z0-9]{5,60}");

	private static final Pattern ELSEWHERE = Pattern.compile("apply (on|at) .*(site|website|company|employer).*",
			Pattern.CASE_INSENSITIVE);

	private final PortalSettings portal;

	private final JsonMapper jsonMapper;

	GeneralJobSearchAgent(PortalSettings portal, JsonMapper jsonMapper) {
		this.portal = portal;
		this.jsonMapper = jsonMapper;
	}

	/** The agents with code of their own, and one of these for every other portal with an address to search at. */
	static List<PortalJobSearchAgent> withGeneral(List<PortalJobSearchAgent> own, List<PortalSettings> portals,
			JsonMapper jsonMapper) {
		return Stream.concat(own.stream(), portals.stream()
			.filter(portal -> !portal.isLinkedIn() && portal.searchUrl() != null)
			.filter(portal -> own.stream().noneMatch(agent -> agent.portal().equals(portal.name())))
			.map(portal -> new GeneralJobSearchAgent(portal, jsonMapper))).toList();
	}

	@Override
	public String portal() {
		return portal.name();
	}

	@Override
	public List<FoundJob> search(PortalTab tab, String portalUrl, String query)
			throws AgentStoppedException, InterruptedException {
		// In a path a plus sign would stay one, so that spaces become %20 there.
		String words = URLEncoder.encode(query.toLowerCase(Locale.ROOT).strip(), StandardCharsets.UTF_8).replace("+", "%20");
		LoadedPage page = tab.load(portal.searchUrl().replace("{query}", words), portal.jobLink());
		if (!page.complete()) {
			tab.keepPage();
			throw new AgentStoppedException("I see no jobs in the results. The page may look different than expected, or "
					+ "you need to sign in: run scripts\\sign-in.ps1.");
		}
		Map<String, FoundJob> jobs = new LinkedHashMap<>();
		for (Element link : Jsoup.parse(page.html(), page.url()).select(portal.jobLink())) {
			String url = link.absUrl("href").replaceFirst("#.*", "");
			String title = title(link);
			if (url.startsWith("https://") && !title.isEmpty() && jobs.size() < MOST_JOBS) {
				String id = id(url);
				jobs.putIfAbsent(id, new FoundJob(portal(), id, url, title, FoundJob.UNKNOWN_COMPANY, null, null, "",
						PosterType.UNKNOWN, null));
			}
		}
		if (jobs.isEmpty()) {
			tab.keepPage();
			throw new AgentStoppedException("The list of results looks different than expected.");
		}
		return List.copyOf(jobs.values());
	}

	/** A link can be a whole card; its heading is the title then. */
	private static String title(Element link) {
		Element heading = link.selectFirst("h1, h2, h3, h4, [class*=title]");
		String text = (heading != null) ? heading.text() : link.text();
		return text.isBlank() ? link.attr("title").strip() : text.strip();
	}

	static String id(String url) {
		String path = url.replaceFirst("https?://[^/]+", "");
		String id = null;
		// The part before the question mark first; what follows is often about the search.
		for (String part : path.split("\\?", 2)) {
			Matcher matcher = ID.matcher(part);
			while (id == null && matcher.find()) {
				id = matcher.group();
			}
			while (matcher.find()) {
				id = matcher.group();
			}
			if (id != null) {
				return id;
			}
		}
		return Integer.toHexString(path.hashCode()) + "-" + path.length();
	}

	@Override
	public Optional<JobDetails> read(PortalTab tab, FoundJob job) throws AgentStoppedException, InterruptedException {
		Document page = Jsoup.parse(tab.load(job.url(), JOB_DATA).html());
		Optional<JobDetails> details = page.select(JOB_DATA)
			.stream()
			.flatMap(script -> postings(parse(script.data())))
			.findFirst()
			.map(data -> details(page, data));
		if (details.isEmpty()) {
			tab.keepPage();
		}
		return details;
	}

	private JobDetails details(Document page, JsonNode data) {
		String description = Jsoup.parse(data.path("description").asString("")).wholeText().strip();
		String skills = data.path("skills").isArray()
				? String.join(", ", data.path("skills").valueStream().map(skill -> skill.asString("")).toList())
				: data.path("skills").asString("");
		Boolean here = applyHere(page);
		return new JobDetails(description + (skills.isBlank() ? "" : "\n\nSkills: " + skills), here,
				Boolean.TRUE.equals(here) ? portal.applyMethods().getFirst() : null,
				blankToNull(data.path("title").asString("")),
				blankToNull(data.path("hiringOrganization").path("name").asString("")), location(data));
	}

	/** Without a described way to apply, the user has to do it. */
	private Boolean applyHere(Document page) {
		if (portal.apply() == null || page.select("a, button").stream().anyMatch(it -> ELSEWHERE.matcher(it.text()).matches())) {
			return false;
		}
		return GeneralApplier.buttons(page, portal.apply().button()).isEmpty() ? null : Boolean.TRUE;
	}

	private static String location(JsonNode data) {
		List<String> places = new ArrayList<>();
		if (data.path("jobLocationType").asString("").equalsIgnoreCase("TELECOMMUTE")) {
			places.add("Remote");
		}
		JsonNode locations = data.path("jobLocation");
		(locations.isArray() ? locations.valueStream() : Stream.of(locations)).forEach(place -> {
			JsonNode address = place.path("address");
			String city = address.isString() ? address.asString("") : address.path("addressLocality").asString("");
			if (city.isBlank()) {
				// Weekday writes its cities here.
				city = address.path("addressRegion").asString("");
			}
			if (!city.isBlank()) {
				places.add(city.strip());
			}
		});
		return places.isEmpty() ? null : String.join(", ", places);
	}

	/** Portals write one object, a list, or a graph of objects. */
	private static Stream<JsonNode> postings(JsonNode node) {
		if (node.isArray()) {
			return node.valueStream().flatMap(GeneralJobSearchAgent::postings);
		}
		if (node.has("@graph")) {
			return postings(node.path("@graph"));
		}
		return node.path("@type").asString("").equals("JobPosting") ? Stream.of(node) : Stream.empty();
	}

	private JsonNode parse(String json) {
		try {
			return jsonMapper.readTree(json);
		}
		catch (JacksonException ex) {
			return jsonMapper.createObjectNode();
		}
	}

	private static String blankToNull(String text) {
		return text.isBlank() ? null : text.strip();
	}

}
