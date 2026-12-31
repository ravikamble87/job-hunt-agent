package com.jobhuntagent.app.sweep;

import com.jobhuntagent.domain.ApplyMethod;
import com.jobhuntagent.domain.PosterType;

/**
 * A job as read from a portal. {@code externalId} is the portal's own id for it.
 * {@code applyMethod} is null if the list of results does not say it; location,
 * experience (as written, such as "12-18 Yrs") and description may be null too.
 */
record FoundJob(String portal, String externalId, String url, String title, String company, String location,
		String experience, String description, PosterType posterType, ApplyMethod applyMethod) {

	/** Not every list of results says it; the page of the job does. */
	static final String UNKNOWN_COMPANY = "Unknown company";

	/** How the ledger and the verdicts call it. */
	String subject() {
		return "job:" + portal + ":" + externalId;
	}

	JobFingerprint fingerprint() {
		return JobFingerprint.of(company, title, location);
	}

	/** With the full text instead of the summary from the list of results. */
	FoundJob with(JobDetails details) {
		return new FoundJob(portal, externalId, url, orElse(details.title(), title), orElse(details.company(), company),
				orElse(details.location(), location), experience, details.description(),
				posterType, details.applyMethod());
	}

	private static String orElse(String better, String known) {
		return (better != null) ? better : known;
	}

}
