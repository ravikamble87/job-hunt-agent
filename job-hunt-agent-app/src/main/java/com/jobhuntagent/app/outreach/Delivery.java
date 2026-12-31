package com.jobhuntagent.app.outreach;

/** How it went. The reasons are sentences for the user. */
public sealed interface Delivery {

	/** {@code conversation} helps to find the reply; null if there is none. */
	record Sent(String conversation) implements Delivery {
	}

	/** For certain, and trying again would not help. */
	record NotSent(String reason) implements Delivery {
	}

	/** Perhaps it was sent. It is never tried again, because nobody should get a message twice. */
	record Unclear(String reason) implements Delivery {
	}

}
