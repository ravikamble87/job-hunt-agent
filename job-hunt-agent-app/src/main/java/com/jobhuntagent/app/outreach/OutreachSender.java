package com.jobhuntagent.app.outreach;

/** Sends messages that the user approved, and nothing else. */
interface OutreachSender {

	/**
	 * Sends what the limits and the send window allow right now; the rest stays approved. Never
	 * sends a message again that may have gone out. {@code afterProblem}: also where a website
	 * stopped the sender earlier today, because the user has looked at it.
	 */
	void send(boolean afterProblem) throws InterruptedException;

	/** Ends after the message that is being sent. */
	void stop();

}
