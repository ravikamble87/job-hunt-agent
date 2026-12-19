package com.jobhuntagent.app.tracker;

import java.util.Locale;
import java.util.regex.Pattern;

/** Text clean-up shared by headings, names and values. */
final class CellText {

	// (?U) makes \s include the non-breaking spaces that pasted text often contains.
	private static final Pattern WHITESPACE = Pattern.compile("(?U)\\s+");

	private static final Pattern EMPTY_OR_DASH = Pattern.compile("[-–—]*");

	private CellText() {
	}

	static String normalise(String text) {
		return WHITESPACE.matcher(text).replaceAll(" ").strip();
	}

	/** Comparison key: equal for texts that differ only in case or spacing. */
	static String key(String text) {
		return normalise(text).toLowerCase(Locale.ROOT);
	}

	/** True for empty cells and for a lone dash, which the tracker uses for "nothing". */
	static boolean isBlank(String text) {
		return EMPTY_OR_DASH.matcher(normalise(text)).matches();
	}

}
