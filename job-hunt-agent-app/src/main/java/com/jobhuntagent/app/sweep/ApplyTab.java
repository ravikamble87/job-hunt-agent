package com.jobhuntagent.app.sweep;

import java.nio.file.Path;
import com.jobhuntagent.app.run.AgentStoppedException;

/**
 * A tab that can also click and type. A type of its own, so that the compiler makes sure
 * that searching can only read.
 */
public interface ApplyTab extends PortalTab {

	/** The page as it is right now. */
	LoadedPage look() throws AgentStoppedException, InterruptedException;

	/**
	 * Clicks the element that matches the CSS selector.
	 * @throws AgentStoppedException if there is not exactly one that can be seen
	 */
	void click(String selector) throws AgentStoppedException, InterruptedException;

	/** Clicks the button or link with exactly these words on it, in any case. */
	void clickButton(String words) throws AgentStoppedException, InterruptedException;

	/** How many buttons and links with exactly these words can be seen. {@link #clickButton} needs one. */
	int visibleButtons(String words) throws AgentStoppedException, InterruptedException;

	/** Puts a file into a file field, which portals often hide. There has to be exactly one. */
	void upload(String selector, Path file) throws AgentStoppedException, InterruptedException;

	/** Clicks a button that opens the window to choose a file, and chooses this one. */
	void uploadWithButton(String words, Path file) throws AgentStoppedException, InterruptedException;

	/** Replaces the text of a field, chosen like in {@link #click}. */
	void type(String selector, String text) throws AgentStoppedException, InterruptedException;

}
