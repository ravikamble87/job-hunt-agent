package com.jobhuntagent.app.linkedin;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/**
 * The addresses and pages of LinkedIn, in one place because they change. Only these selectors
 * need a repair then; see docs/portals.md.
 */
final class LinkedInPages {

	static final String HOME = "https://www.linkedin.com";

	/** The number of a post is in this attribute; the names of the classes change more often. */
	static final String POST = "[data-urn^='urn:li:activity:']";

	static final String JOB = "[data-job-id], [data-occludable-job-id], a[href*='/jobs/view/']";

	static final String PERSON = "main a[href*='/in/']";

	/** Shown when there is no result, so that this is not taken for a new layout. */
	static final String NOTHING = "[class*='no-results'], [class*='search-reusable-search-no-results'], .jobs-search-no-results-banner";

	private static final Pattern JOB_ID = Pattern.compile("/jobs/view/(?:[^/?]*-)?(\\d{6,})");

	private static final Pattern DEGREE = Pattern.compile("\\b(1st|2nd|3rd\\+?)\\b");

	/** {@code connected} is true for a direct contact. */
	record Post(String id, String url, String author, String authorRole, String authorUrl, boolean connected, String text) {
	}

	record Job(String id, String url, String title, String company, String location) {
	}

	record Person(String name, String role, String url, boolean connected) {
	}

	private LinkedInPages() {
	}

	/** The newest first. LinkedIn knows the last day, week and month. */
	static String postSearch(String query, int pastHours) {
		String posted = (pastHours <= 24) ? "past-24h" : (pastHours <= 168) ? "past-week" : "past-month";
		return HOME + "/search/results/content/?keywords=" + encode(query) + "&datePosted=" + encode("\"" + posted + "\"")
				+ "&sortBy=" + encode("\"date_posted\"");
	}

	/** Jobs of the last month. */
	static String jobSearch(String words) {
		return HOME + "/jobs/search/?keywords=" + encode(words) + "&f_TPR=r2592000&sortBy=R";
	}

	static String peopleSearch(String words) {
		return HOME + "/search/results/people/?keywords=" + encode(words);
	}

	static String jobPage(String id) {
		return HOME + "/jobs/view/" + id + "/";
	}

	/** Without posts whose author or text cannot be read. */
	static List<Post> posts(String html) {
		Map<String, Post> posts = new LinkedHashMap<>();
		for (Element post : Jsoup.parse(html, HOME).select(POST)) {
			String id = post.attr("data-urn").replaceFirst("^urn:li:activity:", "");
			Element actor = post.selectFirst("[class*=actor__container], [class*=update-components-actor]");
			Element link = (actor != null ? actor : post).selectFirst("a[href*='/in/'], a[href*='/company/']");
			String author = visible(actor, "[class*=actor__title], [class*=actor__name]");
			String text = Optional.ofNullable(post.selectFirst("[class*=update-components-text], [class*=feed-shared-text]"))
				.map(Element::wholeText)
				.map(whole -> whole.replaceAll("[ \\t]+", " ").replaceAll("\\s*\\n\\s*", "\n").strip())
				.orElse("");
			if (!id.matches("\\d+") || author.isEmpty() || text.isEmpty()) {
				continue;
			}
			posts.putIfAbsent(id, new Post(id, HOME + "/feed/update/urn:li:activity:" + id + "/", name(author),
					visible(actor, "[class*=actor__description]"), (link != null) ? link.absUrl("href").replaceFirst("[?#].*", "") : null,
					"1st".equals(degree(actor.text())), text));
		}
		return List.copyOf(posts.values());
	}

	static List<Job> jobs(String html) {
		Map<String, Job> jobs = new LinkedHashMap<>();
		Document page = Jsoup.parse(html, HOME);
		for (Element card : page.select("[data-job-id], [data-occludable-job-id], li:has(a[href*='/jobs/view/'])")) {
			Element link = card.selectFirst("a[href*='/jobs/view/']");
			String id = card.hasAttr("data-job-id") ? card.attr("data-job-id") : card.attr("data-occludable-job-id");
			if (!id.matches("\\d{6,}")) {
				Matcher matcher = JOB_ID.matcher((link != null) ? link.attr("href") : "");
				id = matcher.find() ? matcher.group(1) : "";
			}
			String title = (link != null) ? visible(link, "strong, span[aria-hidden=true]") : "";
			if (title.isEmpty() && link != null) {
				title = link.text().strip();
			}
			String company = first(card, "[class*=primary-description], [class*=entity-lockup__subtitle], [class*=company-name]");
			if (!id.isEmpty() && !title.isEmpty() && !company.isEmpty()) {
				jobs.putIfAbsent(id, new Job(id, jobPage(id), title, company,
						first(card, "[class*=metadata-wrapper] li, [class*=metadata-item], [class*=entity-lockup__caption]")));
			}
		}
		return List.copyOf(jobs.values());
	}

	/** The text of the page of a job; empty if it is not there. */
	static Optional<String> jobText(String html) {
		Element text = Jsoup.parse(html).selectFirst("#job-details, [class*=jobs-description__content], [class*=jobs-box__html-content]");
		return Optional.ofNullable(text).map(it -> it.wholeText().replaceAll("[ \\t]+", " ").replaceAll("\\s*\\n\\s*", "\n").strip())
			.filter(it -> !it.isEmpty());
	}

	/** People outside of the network of the user have no name on the page and are left out. */
	static List<Person> people(String html) {
		Map<String, Person> people = new LinkedHashMap<>();
		for (Element link : Jsoup.parse(html, HOME).select(PERSON)) {
			Element card = link.closest("li, [data-chameleon-result-urn], [data-view-name=search-entity-result-universal-template]");
			String url = link.absUrl("href").replaceFirst("[?#].*", "");
			String name = name(visible(link, "span[aria-hidden=true]"));
			if (card == null || name.isEmpty() || name.equalsIgnoreCase("LinkedIn Member")) {
				continue;
			}
			List<String> lines = new ArrayList<>(card.select("div, p")
				.stream()
				.filter(it -> it.select("div, p, a, button").size() <= 1 && it.hasText())
				.map(it -> it.text().strip())
				.filter(it -> !it.startsWith(name) && !DEGREE.matcher(it).find() && !it.startsWith("View "))
				.distinct()
				.toList());
			people.putIfAbsent(url, new Person(name, lines.isEmpty() ? null : lines.getFirst(), url, "1st".equals(degree(card.text()))));
		}
		return List.copyOf(people.values());
	}

	private static String degree(String text) {
		Matcher matcher = DEGREE.matcher(text);
		return matcher.find() ? matcher.group(1) : "";
	}

	/** Without the degree and the marks LinkedIn puts behind a name. */
	private static String name(String text) {
		return text.replaceAll("(?i)\\s*(\u2022|\\bverified\\b|\\bpremium\\b|\\(she/|\\(he/|\\(they/).*$", "").strip();
	}

	/** LinkedIn writes most texts twice, once for screen readers. */
	private static String visible(Element parent, String selector) {
		Element element = (parent != null) ? parent.selectFirst(selector) : null;
		if (element == null) {
			return "";
		}
		Element shown = element.selectFirst("span[aria-hidden=true]");
		return ((shown != null) ? shown : element).text().strip();
	}

	private static String first(Element parent, String selector) {
		return Optional.ofNullable(parent.selectFirst(selector)).map(it -> it.text().strip()).orElse("");
	}

	private static String encode(String text) {
		return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
	}

}
