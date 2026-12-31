package com.jobhuntagent.app.answers;

import java.util.List;

/**
 * What a draft may say about the user, and what it must never say. {@code text} has nothing that
 * does not belong into a first message, such as the salary or the phone number.
 */
public record CandidateFacts(String name, String text, List<String> neverClaim, String tone) {

	/** Personal data: never in a log. */
	@Override
	public String toString() {
		return "CandidateFacts";
	}

}
