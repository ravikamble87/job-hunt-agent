package com.jobhuntagent.app.linkedin;

import java.util.Locale;

import com.jobhuntagent.app.outreach.Contact;
import com.jobhuntagent.app.outreach.Delivery;
import com.jobhuntagent.app.outreach.LinkedInMessenger;
import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.sweep.ApplyTab;
import com.jobhuntagent.app.sweep.PortalTab.LoadedPage;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import org.springframework.stereotype.Component;

/** Goes to the profile first, checks that it is the right person, and looks afterwards whether it worked. */
@Component
class BrowserLinkedInMessenger implements LinkedInMessenger {

	private static final String NAME = "main h1";

	private static final String ADD_NOTE = "button[aria-label='Add a note']";

	private static final String NOTE = "textarea[name='message']";

	private static final String SEND_INVITE = "button[aria-label='Send invitation'], button[aria-label='Send now']";

	private static final String PENDING = "main [aria-label^='Pending']";

	private static final String COMPOSE = "main a[href*='/messaging/compose']";

	private static final String MESSAGE = "div.msg-form__contenteditable";

	private static final String SEND_MESSAGE = "button.msg-form__send-button";

	private static final String SENT_MESSAGE = ".msg-s-event-listitem__body";

	private static final int LOOKS = 6;

	private final LinkedInBrowser browser;

	BrowserLinkedInMessenger(LinkedInBrowser browser) {
		this.browser = browser;
	}

	@Override
	public boolean enabled() {
		return browser.enabled();
	}

	@Override
	public Delivery invite(Contact contact, String note, Progress progress) throws AgentStoppedException, InterruptedException {
		try (ApplyTab tab = browser.openToSend()) {
			Document profile = profile(tab, contact);
			if (!isPerson(profile, contact)) {
				return wrongPerson();
			}
			if (profile.selectFirst(PENDING) != null) {
				return new Delivery.NotSent("They have an invitation from you already.");
			}
			browser.shortRest();
			String person = contact.linkedinUrl().replaceFirst(".*/in/", "").replace("/", "");
			if (!tab.load(LinkedInPages.HOME + "/preload/custom-invite/?vanityName=" + person, ADD_NOTE).complete()) {
				return new Delivery.NotSent("LinkedIn offers no invitation with a note for them.");
			}
			tab.click(ADD_NOTE);
			browser.shortRest();
			tab.type(NOTE, note);
			browser.shortRest();
			return send(tab, SEND_INVITE, () -> profile(tab, contact).selectFirst(PENDING) != null);
		}
	}

	@Override
	public Delivery message(Contact contact, String text, Progress progress) throws AgentStoppedException, InterruptedException {
		try (ApplyTab tab = browser.openToSend()) {
			Document profile = profile(tab, contact);
			if (!isPerson(profile, contact)) {
				return wrongPerson();
			}
			Element compose = profile.selectFirst(COMPOSE);
			if (compose == null) {
				return new Delivery.NotSent("LinkedIn offers no message to them. Perhaps you are not connected.");
			}
			browser.shortRest();
			LoadedPage form = tab.load(compose.absUrl("href"), MESSAGE);
			if (!form.complete()) {
				return new Delivery.NotSent("LinkedIn did not open the message.");
			}
			if (!plain(Jsoup.parse(form.html()).text()).contains(plain(contact.firstName()))) {
				return wrongPerson();
			}
			tab.type(MESSAGE, text);
			browser.shortRest();
			String start = plain(text.substring(0, Math.min(40, text.length())));
			return send(tab, SEND_MESSAGE, () -> page(tab.look()).select(SENT_MESSAGE)
				.stream()
				.anyMatch(message -> plain(message.text()).startsWith(start)));
		}
	}

	private interface Proof {

		boolean seen() throws AgentStoppedException, InterruptedException;

	}

	private Delivery send(ApplyTab tab, String button, Proof proof) throws AgentStoppedException, InterruptedException {
		if (page(tab.look()).select(button).size() != 1) {
			return new Delivery.NotSent("The button to send it was not there.");
		}
		// From here on it may be sent, so no error may look like "nothing happened".
		try {
			tab.click(button);
			for (int i = 0; i < LOOKS; i++) {
				browser.shortRest();
				if (proof.seen()) {
					return new Delivery.Sent(null);
				}
			}
			return new Delivery.Unclear("LinkedIn did not confirm it.");
		}
		catch (AgentStoppedException ex) {
			return new Delivery.Unclear(ex.getMessage());
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return new Delivery.Unclear("The app was closed while it was sending.");
		}
	}

	private static Document profile(ApplyTab tab, Contact contact) throws AgentStoppedException, InterruptedException {
		LoadedPage page = tab.load(contact.linkedinUrl(), NAME);
		if (!page.complete()) {
			throw new AgentStoppedException("LinkedIn did not show the profile. Perhaps you need to sign in: run "
					+ "scripts\\sign-in.ps1 linkedin.");
		}
		return page(page);
	}

	private static Document page(LoadedPage page) {
		return Jsoup.parse(page.html(), LinkedInPages.HOME);
	}

	private static boolean isPerson(Document profile, Contact contact) {
		return plain(profile.selectFirst(NAME).text()).contains(plain(contact.firstName()));
	}

	private static Delivery wrongPerson() {
		return new Delivery.NotSent("The profile shows another name, so I wrote nothing.");
	}

	private static String plain(String text) {
		return text.replaceAll("\\s+", " ").strip().toLowerCase(Locale.ROOT);
	}

}
