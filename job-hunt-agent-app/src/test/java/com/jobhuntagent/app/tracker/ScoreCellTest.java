package com.jobhuntagent.app.tracker;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ScoreCellTest {

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			8 - immediate                        | 8   | immediate
			8-immediate                          | 8   | immediate
			9/10 – Immediate (0–3 months) – live | 9   | Immediate (0–3 months) – live
			7/10 – 3–6 months                    | 7   | 3–6 months
			7.5 — 6 months                       | 7.5 | 6 months
			5/10                                 | 5   |
			10                                   | 10  |
			""")
	void readsScoreAndTimeline(String text, BigDecimal score, String timeline) {
		assertThat(ScoreCell.parse(text)).contains(new ScoreCell(score, timeline));
	}

	@Test
	void lineBreaksAndNonBreakingSpacesCountAsSpaces() {
		assertThat(ScoreCell.parse("8\u00a0-\nimmediate")).contains(new ScoreCell(new BigDecimal("8"), "immediate"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "immediate", "high", "0", "11 - immediate", "8 - 9", "8-9 months", "7.25", "45000", "8/5",
			"8/10 if funded – 6 months", "4/10 now – 3–6 months" })
	void doesNotGuessUnclearText(String text) {
		assertThat(ScoreCell.parse(text)).isEmpty();
	}

	@Test
	void rejectsATimelineLongerThanItsColumn() {
		assertThat(ScoreCell.parse("8 - " + "x".repeat(100))).isPresent();
		assertThat(ScoreCell.parse("8 - " + "x".repeat(101))).isEmpty();
	}

}
