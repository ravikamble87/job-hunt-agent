package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentStoppedException;

/**
 * A tab that can also click and type. A type of its own, so that the compiler makes sure
 * that searching can only read.
 */
interface ApplyTab extends PortalTab {

	/** The page as it is right now. */
	LoadedPage look() throws AgentStoppedException, InterruptedException;

	/**
	 * Clicks the element that matches the CSS selector.
	 * @throws AgentStoppedException if there is not exactly one that can be seen
	 */
	void click(String selector) throws AgentStoppedException, InterruptedException;

	/** Replaces the text of a field, chosen like in {@link #click}. */
	void type(String selector, String text) throws AgentStoppedException, InterruptedException;

	/** Keeps the page on this computer, to find out later why it was not understood. */
	void keepPage() throws AgentStoppedException, InterruptedException;

}
