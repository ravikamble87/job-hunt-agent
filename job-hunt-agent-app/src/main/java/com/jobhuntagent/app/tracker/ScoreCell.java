package com.jobhuntagent.app.tracker;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A score cell such as "8", "8 - immediate" or "9/10 – Immediate (0–3 months)".
 * {@code timeline} is null when the cell holds only a score.
 */
record ScoreCell(BigDecimal score, String timeline) {

	/** Length of company.hiring_timeline. */
	private static final int MAX_TIMELINE_LENGTH = 100;

	// One decimal at most, as in numeric(3,1): a rounded score would differ on every import.
	private static final String SCORE = "(?<score>\\d{1,2}(?:\\.\\d)?)(?:\\s*/\\s*10)?";

	// "8-9 months" could be a range, so a dash without a space before it needs a letter after it.
	private static final String SEPARATOR = "(?:\\s+[-–—]\\s*|[-–—]\\s*(?=\\p{L}))";

	// Must contain a letter: "8 - 9" is a range, not a score with a timeline.
	private static final String TIMELINE = "(?<timeline>.*\\p{L}.*)";

	private static final Pattern FORMAT = Pattern.compile(SCORE + "(?:" + SEPARATOR + TIMELINE + ")?");

	/** Empty when the text does not clearly follow the format; the caller reports it. */
	static Optional<ScoreCell> parse(String text) {
		Matcher matcher = FORMAT.matcher(CellText.normalise(text));
		if (!matcher.matches()) {
			return Optional.empty();
		}
		BigDecimal score = new BigDecimal(matcher.group("score"));
		String timeline = matcher.group("timeline");
		boolean scoreInRange = score.compareTo(BigDecimal.ONE) >= 0 && score.compareTo(BigDecimal.TEN) <= 0;
		boolean timelineFits = timeline == null || timeline.length() <= MAX_TIMELINE_LENGTH;
		return scoreInRange && timelineFits ? Optional.of(new ScoreCell(score, timeline)) : Optional.empty();
	}

}
