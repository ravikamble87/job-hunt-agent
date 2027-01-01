package com.jobhuntagent.app.linkedin;

import java.nio.file.Path;

import com.jobhuntagent.app.outreach.LinkedInMessenger;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.sweep.ApplyTab;
import com.jobhuntagent.app.sweep.PortalBrowser;
import com.jobhuntagent.app.sweep.PortalTab;
import org.jsoup.Jsoup;

class BrowserLinkedInMessengerContractTest extends LinkedInMessengerContractTest {

	private String sent;

	@Override
	String sent() {
		return sent;
	}

	@Override
	LinkedInMessenger messenger(Situation situation) {
		sent = null;
		PortalBrowser browser = new PortalBrowser() {

			@Override
			public PortalTab openTab(String portalUrl) {
				throw new AssertionError("Reading is not enough");
			}

			@Override
			public ApplyTab openTabToApply(String portalUrl) {
				return new Tab(situation);
			}

		};
		return new BrowserLinkedInMessenger(new LinkedInBrowser(browser, FakeLinkedIn.SETTINGS, true, length -> {
		}));
	}

	/** A profile, and behind it the two forms. */
	private class Tab implements ApplyTab {

		private final Situation situation;

		private String url;

		private String typed;

		Tab(Situation situation) {
			this.situation = situation;
		}

		@Override
		public LoadedPage load(String url, String expected) throws AgentStoppedException {
			if (situation == Situation.WARNING_BEFORE || (situation == Situation.WARNING_AFTER && sent != null)) {
				throw new AgentStoppedException("Are you a human?");
			}
			this.url = url;
			return new LoadedPage(url, html(), Jsoup.parse(html()).selectFirst(expected) != null);
		}

		@Override
		public LoadedPage look() {
			return new LoadedPage(url, html(), true);
		}

		private String html() {
			if (url.contains("/in/")) {
				boolean pending = situation == Situation.ALREADY_INVITED || (sent != null && situation != Situation.NO_CONFIRMATION);
				return "<main><h1>" + (situation == Situation.OTHER_NAME ? "Lee Roe" : "Kim Doe") + "</h1>"
						+ (pending ? "<button aria-label='Pending, click to withdraw'>Pending</button>" : "")
						+ "<a href='/messaging/compose/?to=1'>Message</a></main>";
			}
			if (situation == Situation.NO_FORM) {
				return "<p>Try Premium</p>";
			}
			return url.contains("custom-invite")
					? "<button aria-label='Add a note'></button><textarea name='message'></textarea><button aria-label='Send invitation'></button>"
					: "<h2>Kim Doe</h2><div class='msg-form__contenteditable'></div><button class='msg-form__send-button'></button>"
							+ (sent != null ? "<p class='msg-s-event-listitem__body'>" + sent + "</p>" : "");
		}

		@Override
		public void type(String selector, String text) {
			typed = text;
		}

		@Override
		public void click(String selector) throws InterruptedException {
			if (selector.toLowerCase().contains("send")) {
				sent = typed;
				if (situation == Situation.CLOSED_WHILE_SENDING) {
					throw new InterruptedException();
				}
			}
		}

		@Override
		public LoadedPage scroll() {
			throw new UnsupportedOperationException();
		}

		@Override
		public int visibleButtons(String words) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void clickButton(String words) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void upload(String selector, Path file) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void uploadWithButton(String words, Path file) {
			throw new UnsupportedOperationException();
		}

		@Override
		public void keepPage() {
		}

		@Override
		public void close() {
		}

	}

}
