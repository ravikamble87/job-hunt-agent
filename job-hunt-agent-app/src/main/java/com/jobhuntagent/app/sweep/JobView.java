package com.jobhuntagent.app.sweep;

import java.util.List;

import com.jobhuntagent.domain.JobDecision;

/** A posting for the jobs page. {@code read} is false if only the list of results was seen. */
record JobView(long id, String portal, String url, String title, String company, String location, String experience,
		String posterType, Boolean applyHere, boolean read, Integer score, List<String> reasons, String scoredBy,
		String claimedOn, JobDecision decision) {
}
