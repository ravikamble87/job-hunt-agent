package com.jobhuntagent.app.sweep;

import com.jobhuntagent.domain.ApplyMethod;
import com.jobhuntagent.domain.PosterType;

/**
 * A job as read from a portal. {@code externalId} is the portal's own id for it.
 * {@code applyMethod} is null if one can only apply on another site; location,
 * experience (as written, such as "12-18 Yrs") and description may be null too.
 */
record FoundJob(String portal, String externalId, String url, String title, String company, String location,
		String experience, String description, PosterType posterType, ApplyMethod applyMethod) {

	JobFingerprint fingerprint() {
		return JobFingerprint.of(company, title, location);
	}

}
