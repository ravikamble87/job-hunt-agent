package com.jobhuntagent.app.settings;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import org.springframework.boot.context.properties.bind.DefaultValue;

/** Rules give the score. A model looks only at scores from {@code borderlineFrom} to {@code borderlineTo}. */
public record ScoringSettings(@Min(0) @Max(60) int experienceYears,
		@DefaultValue("6") @Min(0) @Max(10) int borderlineFrom, @DefaultValue("8") @Min(0) @Max(10) int borderlineTo,
		@NotEmpty List<@Valid Criterion> criteria) {

	@AssertTrue(message = "must have criteria whose points add up to 10")
	public boolean isPointsComplete() {
		return criteria == null || criteria.stream().mapToInt(Criterion::points).sum() == 10;
	}

	/**
	 * Gives {@code pointsPerWord} for each different word found, up to {@code points}. Without
	 * {@code pointsPerWord} one word is enough for all of them. A job without any word of a
	 * {@code required} criterion can never score well.
	 */
	public record Criterion(@NotBlank String name, @Min(1) @Max(10) int points, @Min(1) Integer pointsPerWord,
			boolean titleOnly, boolean required, @NotEmpty List<@NotBlank String> words) {

		public int pointsFor(int wordsFound) {
			return (wordsFound == 0) ? 0
					: (pointsPerWord == null) ? points : Math.min(points, wordsFound * pointsPerWord);
		}

	}

}
