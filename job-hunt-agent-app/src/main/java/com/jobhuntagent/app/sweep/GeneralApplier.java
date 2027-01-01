package com.jobhuntagent.app.sweep;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.jobhuntagent.app.answers.ScreeningAnswers.Answer;
import com.jobhuntagent.app.answers.ScreeningQuestion;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.PortalSettings;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/**
 * Applies on portals where one click is enough. The settings say what the button is called and
 * what the portal says afterwards. If the portal asks anything, the job is left to the
 * user: a form that nobody has looked at is not filled in on a guess.
 */
class GeneralApplier implements PortalApplier {

	private static final Pattern SIGN_IN = Pattern.compile("(candidate |job ?seeker )?(log ?in|sign ?in)( / register)?",
			Pattern.CASE_INSENSITIVE);

	private static final String FORM = "form input:not([type=hidden]), form textarea, form select, [role=dialog] input, "
			+ "[role=dialog] textarea";

	private static final int LOOKS = 30;

	private final PortalSettings portal;

	private final PortalSettings.Apply pages;

	private final Duration betweenLooks;

	GeneralApplier(PortalSettings portal, Duration betweenLooks) {
		this.portal = portal;
		this.pages = portal.apply();
		this.betweenLooks = betweenLooks;
	}

	/** The ones with code of their own, and one of these for every other portal whose way to apply is described. */
	static List<PortalApplier> withGeneral(List<PortalApplier> own, List<PortalSettings> portals) {
		return Stream.concat(own.stream(), portals.stream()
			.filter(portal -> !portal.isLinkedIn() && portal.apply() != null)
			.filter(portal -> own.stream().noneMatch(applier -> applier.portal().equals(portal.name())))
			.map(portal -> new GeneralApplier(portal, Duration.ofMillis(500)))).toList();
	}

	@Override
	public String portal() {
		return portal.name();
	}

	@Override
	public Preparation prepare(ApplyTab tab, String url) throws AgentStoppedException, InterruptedException {
		tab.load(url, "a, button");
		Document page = null;
		for (int i = 0; i < 6; i++) {
			Thread.sleep(betweenLooks);
			page = Jsoup.parse(tab.look().html());
		}
		if (page.select("a, button").stream().anyMatch(it -> SIGN_IN.matcher(it.text().strip()).matches())) {
			throw new AgentStoppedException(
					"You are not signed in to " + portal() + ". Run scripts\\sign-in.ps1 once, then try again.");
		}
		if (says(page, pages.confirmation()) || !buttons(page, pages.alreadyApplied()).isEmpty()) {
			return new Applied();
		}
		if (buttons(page, pages.button()).isEmpty()) {
			return new LeftToUser("I see no button to apply. The job may be closed, or one applies on another website.");
		}
		// The click needs exactly one. Afterwards the job is reserved, and then nobody could say that nothing was sent.
		int visible = tab.visibleButtons(pages.button());
		if (visible != 1) {
			tab.keepPage();
			return new LeftToUser((visible == 0) ? "The button to apply is there, but I cannot see it."
					: "I see " + visible + " buttons to apply and do not know which one is right.");
		}
		return new Ready();
	}

	@Override
	public Result submit(ApplyTab tab, String url, Function<ScreeningQuestion, Answer> answers, RunEvents events)
			throws AgentStoppedException, InterruptedException {
		int fields = Jsoup.parse(tab.look().html()).select(FORM).size();
		tab.clickButton(pages.button());
		for (int i = 0; i < LOOKS; i++) {
			Thread.sleep(betweenLooks);
			Document page = Jsoup.parse(tab.look().html());
			if (says(page, pages.confirmation())) {
				return new Applied();
			}
			// Some portals show an empty form for a moment before they confirm.
			if (i >= LOOKS / 3 && page.select(FORM).size() > fields) {
				tab.keepPage();
				return (prepare(tab, url) instanceof Ready) ? new LeftToUser("It asks questions that I cannot answer.")
						: new Unclear("It asked questions, and afterwards the page looked different.");
			}
		}
		tab.keepPage();
		return (prepare(tab, url) instanceof Applied applied) ? applied
				: new Unclear(portal() + " did not say whether the application was sent.");
	}

	private static boolean says(Document page, String words) {
		Document text = page.clone();
		text.select("script, style").remove();
		return text.text().toLowerCase(Locale.ROOT).contains(words.toLowerCase(Locale.ROOT));
	}

	/** Buttons and links with exactly these words on them. */
	static List<Element> buttons(Document page, String words) {
		return page.select("button, a, [role=button], input[type=submit]")
			.stream()
			.filter(it -> (it.hasText() ? it.text() : it.attr("value")).strip().equalsIgnoreCase(words))
			.toList();
	}

}
