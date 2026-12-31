package com.jobhuntagent.app.profile;

import java.util.stream.Collectors;

/** The profile as text for a prompt, for other packages. */
public record ProfileText(String name, String text) {

	static ProfileText of(CandidateProfile facts) {
		String employers = facts.employers()
			.stream()
			.map(employer -> employer.name() + " ("
					+ employer.positions()
						.stream()
						.map(position -> position.title() + ", " + position.start() + " to "
								+ ((position.end() != null) ? position.end() : "today"))
						.collect(Collectors.joining("; "))
					+ ")")
			.collect(Collectors.joining(", "));
		String proof = facts.proofPoints().stream().map(point -> "- " + point.statement()).collect(Collectors.joining("\n"));
		return new ProfileText(facts.name(), "Titles: " + String.join(", ", facts.approvedTitles()) + "\nEmployers: "
				+ employers + "\nAchievements:\n" + proof);
	}

}
