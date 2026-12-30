package com.jobhuntagent.app.answers;

import java.util.List;

/** A question of an application form. Only a CHOICE has {@code options}. */
public record ScreeningQuestion(String text, Kind kind, List<String> options) {

	public enum Kind {

		TEXT, NUMBER, CHOICE

	}

	public static ScreeningQuestion text(String text) {
		return new ScreeningQuestion(text, Kind.TEXT, List.of());
	}

	public static ScreeningQuestion number(String text) {
		return new ScreeningQuestion(text, Kind.NUMBER, List.of());
	}

	public static ScreeningQuestion choice(String text, List<String> options) {
		return new ScreeningQuestion(text, Kind.CHOICE, List.copyOf(options));
	}

}
