package com.jobhuntagent.app.sweep;

import java.util.Locale;

import com.jobhuntagent.domain.ApplyMethod;
import com.jobhuntagent.domain.PosterType;
import com.jobhuntagent.domain.WorkMode;

/**
 * A job as read from a portal. {@code externalId} is the portal's own id for it.
 * {@code applyMethod} is null if the list of results does not say it; location,
 * experience (as written, such as "12-18 Yrs") and description may be null too.
 */
public record FoundJob(String portal, String externalId, String url, String title, String company, String location,
		String experience, String description, PosterType posterType, ApplyMethod applyMethod) {

	/** Not every list of results says it; the page of the job does. */
	public static final String UNKNOWN_COMPANY = "Unknown company";

	/** How the ledger and the verdicts call it. */
	public String subject() {
		return "job:" + portal + ":" + externalId;
	}

	/** As far as the list of results tells it. */
	WorkMode workMode() {
		String text = (title + " " + location).toLowerCase(Locale.ROOT);
		return text.contains("hybrid") ? WorkMode.HYBRID : text.matches("(?s).*\\b(remote|work from home|wfh)\\b.*") ? WorkMode.REMOTE
				: text.matches("(?s).*\\b(on-?site|in office)\\b.*") ? WorkMode.ONSITE : null;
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
