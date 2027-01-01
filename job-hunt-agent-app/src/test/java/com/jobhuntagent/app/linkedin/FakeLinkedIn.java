package com.jobhuntagent.app.linkedin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.LinkedInSettings;
import com.jobhuntagent.app.sweep.ApplyTab;
import com.jobhuntagent.app.sweep.PortalBrowser;
import com.jobhuntagent.app.sweep.PortalTab;
import org.jsoup.Jsoup;
import org.mockito.Mockito;

/** Pages that are invented, but built like the real ones. */
class FakeLinkedIn implements PortalBrowser {

	static final String POST = """
			<div data-urn="urn:li:activity:%1$s"><div class="update-components-actor__container">
			<a href="https://www.linkedin.com/in/person-%1$s?mini=1"><span class="update-components-actor__title"><span aria-hidden="true">Person %1$s</span>
			<span class="visually-hidden">Person %1$s</span></span></a><span class="update-components-actor__description">
			<span aria-hidden="true">%2$s</span></span><span class="update-components-actor__supplementary">\u2022 %3$s</span></div>
			<div class="update-components-text">%4$s</div></div>""";

	static final String JOB = """
			<li data-occludable-job-id="%1$s"><a href="/jobs/view/%1$s/?x=1"><span aria-hidden="true"><strong>%2$s</strong></span></a>
			<div class="artdeco-entity-lockup__subtitle">%3$s</div><ul class="job-card-container__metadata-wrapper"><li>%4$s</li></ul></li>""";

	static final String PERSON = """
			<li><div><a href="https://www.linkedin.com/in/%1$s?x=1"><span aria-hidden="true">%1$s</span></a></div>
			<div>\u2022 %2$s</div><div>%3$s</div><div>Pune</div></li>""";

	static final LinkedInSettings SETTINGS = new LinkedInSettings("java hiring", 24, 3, 5, 250, 5, 5, 45, 120, 5);

	final List<String> visited = new ArrayList<>();

	final List<Duration> pauses = new ArrayList<>();

	/** The first entry whose key is in the address; each further page is seen after scrolling. */
	final Map<String, List<String>> pages = new LinkedHashMap<>();

	final LinkedInBrowser browser = new LinkedInBrowser(this, SETTINGS, true, pauses::add);

	final AgentRunner.Progress progress = Mockito.mock(AgentRunner.Progress.class);

	FakeLinkedIn() {
		Mockito.when(progress.events()).thenReturn(Mockito.mock(RunEvents.class));
	}

	FakeLinkedIn with(String address, String... html) {
		pages.put(address, List.of(html));
		return this;
	}

	@Override
	public PortalTab openTab(String portalUrl) {
		return new PortalTab() {

			private String url;

			private int seen;

			@Override
			public LoadedPage load(String url, String expected) {
				visited.add(url);
				this.url = url;
				this.seen = 0;
				LoadedPage page = page();
				return new LoadedPage(url, page.html(), Jsoup.parse(page.html()).selectFirst(expected) != null);
			}

			@Override
			public LoadedPage scroll() {
				seen++;
				return page();
			}

			private LoadedPage page() {
				List<String> html = pages.entrySet()
					.stream()
					.filter(page -> url.contains(page.getKey()))
					.findFirst()
					.map(Map.Entry::getValue)
					.orElse(List.of(""));
				return new LoadedPage(url, "<main>" + html.get(Math.min(seen, html.size() - 1)) + "</main>", true);
			}

			@Override
			public void keepPage() {
			}

			@Override
			public void close() {
			}

		};
	}

	@Override
	public ApplyTab openTabToApply(String portalUrl) {
		throw new AssertionError("Reading LinkedIn must not be able to click");
	}

}
