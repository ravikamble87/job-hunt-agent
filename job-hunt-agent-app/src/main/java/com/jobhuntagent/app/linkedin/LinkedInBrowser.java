package com.jobhuntagent.app.linkedin;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.LinkedInSettings;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.app.sweep.ApplyTab;
import com.jobhuntagent.app.sweep.PortalBrowser;
import com.jobhuntagent.app.sweep.PortalTab;
import com.jobhuntagent.app.sweep.PortalTab.LoadedPage;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The only way to LinkedIn: one page after the other, with long pauses. That there is only one
 * session at a time is ensured by {@code AgentRunner}, which lets one agent work at a place.
 */
@Component
public class LinkedInBrowser {

	/** The place under which every LinkedIn agent runs. */
	public static final String PLACE = PortalSettings.LINKEDIN;

	interface Pause {

		void sleep(Duration length) throws InterruptedException;

	}

	private final PortalBrowser browser;

	private final LinkedInSettings settings;

	private final boolean enabled;

	private final Pause pause;

	@Autowired
	LinkedInBrowser(PortalBrowser browser, JobHuntSettings settings) {
		this(browser, settings.linkedin(), settings.portals().stream().anyMatch(portal -> portal.isLinkedIn() && portal.enabled()),
				Thread::sleep);
	}

	LinkedInBrowser(PortalBrowser browser, LinkedInSettings settings, boolean enabled, Pause pause) {
		this.browser = browser;
		this.settings = settings;
		this.enabled = enabled;
		this.pause = pause;
	}

	public boolean enabled() {
		return enabled;
	}

	Visit read(Progress progress) throws AgentStoppedException, InterruptedException {
		check();
		return new Visit(browser.openTab(LinkedInPages.HOME), progress);
	}

	/** Only for something the user has approved. */
	public ApplyTab openToSend() throws AgentStoppedException, InterruptedException {
		check();
		return browser.openTabToApply(LinkedInPages.HOME);
	}

	private void check() throws AgentStoppedException {
		if (!enabled) {
			throw new AgentStoppedException("LinkedIn is switched off in the settings.");
		}
	}

	/** Before each page but the first. */
	public void rest(Progress progress) throws InterruptedException {
		Duration length = Duration.ofMillis(ThreadLocalRandom.current()
			.nextLong(settings.minDelaySeconds() * 1000L, settings.maxDelaySeconds() * 1000L + 1));
		progress.waiting("Waiting before the next page, so that LinkedIn is not rushed.", length);
		pause.sleep(length);
	}

	/** Between two clicks on the same page. */
	void shortRest() throws InterruptedException {
		pause.sleep(Duration.ofMillis(ThreadLocalRandom.current().nextLong(1500, 4000)));
	}

	/** One tab, used like a person would. */
	class Visit implements AutoCloseable {

		private final PortalTab tab;

		private final Progress progress;

		private boolean first = true;

		private Visit(PortalTab tab, Progress progress) {
			this.tab = tab;
			this.progress = progress;
		}

		/** Empty results are fine; a page that shows neither results nor "nothing found" is a reason to stop. */
		LoadedPage open(String url, String expected, String activity) throws AgentStoppedException, InterruptedException {
			if (!first) {
				rest(progress);
			}
			first = false;
			progress.doing(activity);
			LoadedPage page = tab.load(url, expected + ", " + LinkedInPages.NOTHING);
			if (!page.complete()) {
				throw new AgentStoppedException("LinkedIn looks different than expected. Perhaps you need to sign in: run "
						+ "scripts\\sign-in.ps1 linkedin.");
			}
			return page;
		}

		LoadedPage scroll() throws AgentStoppedException, InterruptedException {
			pause.sleep(Duration.ofMillis(ThreadLocalRandom.current().nextLong(2000, 6000)));
			return tab.scroll();
		}

		@Override
		public void close() {
			tab.close();
		}

	}

}
