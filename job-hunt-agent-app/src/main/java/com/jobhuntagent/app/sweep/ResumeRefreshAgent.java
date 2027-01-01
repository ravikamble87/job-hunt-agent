package com.jobhuntagent.app.sweep;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.settings.PathSettings;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.app.settings.PortalSettings.Refresh;
import com.jobhuntagent.app.sweep.PortalTab.LoadedPage;
import com.jobhuntagent.app.verify.Output;
import com.jobhuntagent.app.verify.OutputVerifier;
import com.jobhuntagent.app.verify.Rule;
import com.jobhuntagent.app.verify.Verification;
import com.jobhuntagent.domain.AgentType;
import org.jsoup.Jsoup;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Uploads the same resume again. That makes the profile fresh and changes no word in it, so
 * there is nothing to undo. Where the pages have their buttons is in the settings.
 */
@Component
class ResumeRefreshAgent implements PortalRefreshAgent {

	private static final Pattern DATE = Pattern.compile("\\{([^}]+)}");

	private static final int LOOKS = 20;

	private final PortalBrowser browser;

	private final OutputVerifier verifier;

	private final Path resume;

	private final Clock clock;

	private final Duration betweenLooks;

	@Autowired
	ResumeRefreshAgent(PortalBrowser browser, OutputVerifier verifier, PathSettings paths, Clock clock) {
		this(browser, verifier, paths.resumeFile(), clock, Duration.ofMillis(500));
	}

	ResumeRefreshAgent(PortalBrowser browser, OutputVerifier verifier, Path resume, Clock clock, Duration betweenLooks) {
		this.browser = browser;
		this.verifier = verifier;
		this.resume = resume;
		this.clock = clock;
		this.betweenLooks = betweenLooks;
	}

	@Override
	public boolean canRefresh(PortalSettings portal) {
		return portal.refresh() != null;
	}

	@Override
	public String refresh(PortalSettings portal, Progress progress) throws AgentStoppedException, InterruptedException {
		if (!Files.isRegularFile(resume)) {
			throw new AgentStoppedException("I cannot find your resume. Its place is in the settings file.");
		}
		Refresh pages = portal.refresh();
		progress.doing("Opening your profile.");
		try (ApplyTab tab = browser.openTabToApply(pages.url())) {
			open(tab, pages);
			// Another tool of the user, or an earlier run, may have done it.
			if (proven(tab, pages, true)) {
				return "Your profile was fresh already.";
			}
			Verification verification = null;
			for (int i = 0; i < 2; i++) {
				if (i > 0) {
					progress.events().say("The page did not confirm it. I try it once more.");
					open(tab, pages);
				}
				progress.doing("Uploading your resume again.");
				upload(tab, pages);
				boolean proven = proven(tab, pages, false);
				if (!proven) {
					open(tab, pages);
					proven = proven(tab, pages, false);
				}
				verification = verifier.verify(Output.ofWork(AgentType.PORTAL_REFRESH, "profile:" + portal.name(),
						"The profile on " + portal.name() + " was refreshed.",
						Rule.holds(proven, "The page does not say that the profile was updated today.")), progress.events());
				if (!verification.failed()) {
					return "Your profile is fresh again.";
				}
			}
			tab.keepPage();
			throw new AgentStoppedException(
					"I uploaded your resume, but the page does not say so. Please look at your profile on " + portal.name() + ".");
		}
	}

	private static void open(ApplyTab tab, Refresh pages) throws AgentStoppedException, InterruptedException {
		LoadedPage page = tab.load(pages.url(), pages.expected());
		if (!page.complete()) {
			tab.keepPage();
			throw new AgentStoppedException("I do not see your profile. Perhaps you need to sign in: run scripts\\sign-in.ps1.");
		}
	}

	private void upload(ApplyTab tab, Refresh pages) throws AgentStoppedException, InterruptedException {
		for (String button : pages.before()) {
			tab.clickButton(button);
			Thread.sleep(betweenLooks);
		}
		if (pages.resumeInput() != null) {
			tab.upload(pages.resumeInput(), resume);
		}
		else {
			tab.uploadWithButton(pages.resumeButton(), resume);
		}
		if (pages.after() != null) {
			Thread.sleep(betweenLooks);
			tab.clickButton(pages.after());
		}
	}

	/** {@code onlyDated}: words without a date in them do not say when it was. */
	private boolean proven(ApplyTab tab, Refresh pages, boolean onlyDated) throws AgentStoppedException, InterruptedException {
		List<String> proofs = pages.proof()
			.stream()
			.filter(proof -> !onlyDated || DATE.matcher(proof).find())
			.map(proof -> plain(withDate(proof, BusinessTime.dateOf(clock.instant()))))
			.toList();
		// Before the upload one short look is enough; afterwards the portal may need a moment.
		for (int i = 0; i < (onlyDated ? 2 : LOOKS) && !proofs.isEmpty(); i++) {
			Thread.sleep(betweenLooks);
			String text = plain(Jsoup.parse(tab.look().html()).text());
			if (proofs.stream().anyMatch(text::contains)) {
				return true;
			}
		}
		return false;
	}

	static String withDate(String proof, LocalDate day) {
		return DATE.matcher(proof)
			.replaceAll(match -> DateTimeFormatter.ofPattern(match.group(1), Locale.ENGLISH).format(day));
	}

	private static String plain(String text) {
		return text.replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
	}

}
