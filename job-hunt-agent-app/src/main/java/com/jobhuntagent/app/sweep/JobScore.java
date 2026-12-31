package com.jobhuntagent.app.sweep;

import java.util.List;

import com.jobhuntagent.domain.ScoredBy;

/** From 0 to 10. The reasons are short texts for the user. */
public record JobScore(int points, List<String> reasons, ScoredBy scoredBy) {

	public JobScore {
		if (points < 0 || points > 10) {
			throw new IllegalArgumentException("Not a score from 0 to 10: " + points);
		}
		reasons = List.copyOf(reasons);
	}

}
