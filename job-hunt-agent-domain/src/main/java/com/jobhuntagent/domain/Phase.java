package com.jobhuntagent.domain;

/** The parts of the daily run. None needs the result of another. */
public enum Phase {

	PORTALS(1, "Job portals", "I refresh your profile, look for jobs and give them points."),
	LINKEDIN_POSTS(2, "LinkedIn hiring posts", "I look for people who write that they are hiring."),
	TARGET_COMPANIES(3, "Target companies", "I look for companies that fit you, and for jobs and people there."),
	CONTACTS_AND_ACTIONS(4, "Contacts and actions", "You decide what is sent. I do nothing without your yes."),
	CLOSE_AND_EXPORT(5, "Tidy up and export", "I put old things away and write your Excel file.");

	private final int number;

	private final String title;

	private final String explanation;

	Phase(int number, String title, String explanation) {
		this.number = number;
		this.title = title;
		this.explanation = explanation;
	}

	public int number() {
		return number;
	}

	public String title() {
		return title;
	}

	/** In words a child understands. */
	public String explanation() {
		return explanation;
	}

}
