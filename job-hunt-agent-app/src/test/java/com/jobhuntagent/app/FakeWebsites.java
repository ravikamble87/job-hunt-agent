package com.jobhuntagent.app;

import java.nio.file.Path;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.sweep.ApplyTab;
import com.jobhuntagent.app.sweep.PortalBrowser;
import com.jobhuntagent.app.sweep.PortalTab;
import org.jsoup.Jsoup;

/** Two invented job portals and an invented LinkedIn, which remember what was clicked. */
class FakeWebsites implements PortalBrowser {

	private static final String TEXT = "Java, Spring Boot, Microservices, Kafka, AWS and Kubernetes for a bank. 12 to 18 years.";

	/** What went out, such as "apply https://alpha.test/job/1001". */
	final List<String> sent = new CopyOnWriteArrayList<>();

	final List<String> uploads = new CopyOnWriteArrayList<>();

	/** Would mean two visitors on LinkedIn at the same time. */
	final List<String> mistakes = new CopyOnWriteArrayList<>();

	private final Set<Tab> onLinkedIn = ConcurrentHashMap.newKeySet();

	private final Clock clock;

	FakeWebsites(Clock clock) {
		this.clock = clock;
	}

	@Override
	public PortalTab openTab(String portalUrl) {
		return new Tab(portalUrl);
	}

	@Override
	public ApplyTab openTabToApply(String portalUrl) {
		return new Tab(portalUrl);
	}

	private class Tab implements ApplyTab {

		private String url = "";

		private String typed;

		Tab(String portal) {
			if (portal.contains("linkedin.com")) {
				onLinkedIn.add(this);
				if (onLinkedIn.size() > 1) {
					mistakes.add("Two tabs on LinkedIn");
				}
			}
		}

		@Override
		public LoadedPage load(String url, String expected) {
			this.url = url;
			String html = html();
			return new LoadedPage(url, html, Jsoup.parse(html).selectFirst(expected) != null);
		}

		@Override
		public LoadedPage scroll() {
			return look();
		}

		@Override
		public LoadedPage look() {
			return new LoadedPage(url, html(), true);
		}

		@Override
		public void clickButton(String words) {
			sent.add("apply " + url);
		}

		@Override
		public int visibleButtons(String words) {
			return 1;
		}

		@Override
		public void click(String selector) {
			if (selector.toLowerCase(Locale.ROOT).contains("send")) {
				sent.add("linkedin " + typed);
			}
		}

		@Override
		public void type(String selector, String text) {
			typed = text;
		}

		@Override
		public void upload(String selector, Path file) {
			uploads.add(url);
		}

		@Override
		public void uploadWithButton(String words, Path file) {
			uploads.add(url);
		}

		@Override
		public void keepPage() {
		}

		@Override
		public void close() {
			onLinkedIn.remove(this);
		}

		private String html() {
			if (url.contains("linkedin.com")) {
				return linkedIn();
			}
			if (url.endsWith("/profile")) {
				return "<input type=file>" + (uploads.contains(url) ? "Updated on "
						+ DateTimeFormatter.ISO_LOCAL_DATE.format(BusinessTime.dateOf(clock.instant())) : "");
			}
			if (url.contains("/search")) {
				// The same opening is on both portals, under slightly different names.
				return url.contains("alpha") ? "<a href='/job/1001'>Java Lead</a><a href='/job/1002'>Java Architect</a>"
						: "<a href='/job/2001'>Java Lead</a>";
			}
			boolean elsewhere = url.endsWith("1002");
			return job(elsewhere ? "Java Architect" : "Java Lead", elsewhere ? "Hooli" : url.contains("alpha") ? "Globex" : "GLOBEX Pvt. Ltd.")
					+ (sent.contains("apply " + url) ? "<p>Your application has been submitted</p>"
							: elsewhere ? "<a href='https://hooli.test'>Apply on company site</a>" : "<button>Apply</button>");
		}

		private String job(String title, String company) {
			return """
					<script type='application/ld+json'>{"@type": "JobPosting", "title": "%s", "description": "%s",
					"hiringOrganization": {"name": "%s"}, "jobLocation": {"address": {"addressLocality": "Pune"}}}</script>"""
				.formatted(title, TEXT, company);
		}

		private String linkedIn() {
			if (url.contains("/results/content/")) {
				return """
						<main><div data-urn="urn:li:activity:77"><div class="update-components-actor__container">
						<a href="https://www.linkedin.com/in/rita"><span class="update-components-actor__title"><span aria-hidden="true">Rita</span></span></a>
						<span class="update-components-actor__description"><span aria-hidden="true">Recruiter at Umbrella</span></span>
						<span class="update-components-actor__supplementary">\u2022 2nd</span></div><div class="update-components-text">We are hiring a
						Java Tech Lead at Umbrella in Pune. %s Mail to rita@umbrella.test</div></div></main>""".formatted(TEXT);
			}
			if (url.contains("/jobs/search/")) {
				return !url.toLowerCase(Locale.ROOT).contains("initrode") ? "<main><div class='jobs-search-no-results-banner'>Nothing</div></main>" : """
						<main><li data-occludable-job-id="1000001"><a href="/jobs/view/1000001/"><span aria-hidden="true"><strong>Java Lead</strong></span></a>
						<div class="artdeco-entity-lockup__subtitle">Initrode</div><ul class="job-card-container__metadata-wrapper"><li>Pune</li></ul></li></main>""";
			}
			if (url.contains("/jobs/view/")) {
				return "<main><div id='job-details'>" + TEXT + "</div></main>";
			}
			if (url.contains("/results/people/")) {
				List<String> people = new ArrayList<>();
				for (String company : List.of("Globex", "Hooli", "Initrode")) {
					if (url.toLowerCase(Locale.ROOT).contains(company.toLowerCase(Locale.ROOT))) {
						people.add("""
								<li><div><a href="https://www.linkedin.com/in/%1$s"><span aria-hidden="true">Kim %1$s</span></a></div>
								<div>\u2022 2nd</div><div>Technical Recruiter at %1$s</div><div>Pune</div></li>""".formatted(company));
					}
				}
				return "<main>" + String.join("", people) + "</main>";
			}
			if (url.contains("custom-invite")) {
				return "<button aria-label='Add a note'></button><textarea name='message'></textarea><button aria-label='Send invitation'></button>";
			}
			String person = url.replaceFirst(".*/in/", "").replaceFirst("[/?].*", "");
			return "<main><h1>Kim " + person + "</h1>" + (typed != null ? "<button aria-label='Pending, click to withdraw'>Pending</button>" : "")
					+ "</main>";
		}

	}

}
