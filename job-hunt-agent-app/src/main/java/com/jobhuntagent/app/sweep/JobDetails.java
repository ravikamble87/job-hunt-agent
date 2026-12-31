package com.jobhuntagent.app.sweep;

import com.jobhuntagent.domain.ApplyMethod;

/**
 * What only the page of a job tells. {@code applyHere} is false if one has to apply on
 * another site, and null if the page does not say. Title, company and location are null unless
 * the page knows them better than the list of results.
 */
public record JobDetails(String description, Boolean applyHere, ApplyMethod applyMethod, String title, String company,
		String location) {

	public JobDetails(String description, Boolean applyHere, ApplyMethod applyMethod) {
		this(description, applyHere, applyMethod, null, null, null);
	}
}
