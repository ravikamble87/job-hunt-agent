package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentStoppedException;

/** For one thread at a time, like a person working in one tab. */
public interface PortalTab extends AutoCloseable {

	/**
	 * Opens a page and waits a while for an element that matches the CSS selector
	 * {@code expected}.
	 * @throws AgentStoppedException if the portal shows a captcha, sign-in or warning instead.
	 * Nobody tries to get around these.
	 */
	LoadedPage load(String url, String expected) throws AgentStoppedException, InterruptedException;

	/** Moves down on the open page, so that it loads more, and returns the page. */
	LoadedPage scroll() throws AgentStoppedException, InterruptedException;

	/** Keeps the page on this computer, to find out later why it was not understood. */
	void keepPage() throws AgentStoppedException, InterruptedException;

	@Override
	void close();

	/** {@code complete} is false if the expected element did not appear. */
	record LoadedPage(String url, String html, boolean complete) {
	}

}
