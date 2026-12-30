package com.jobhuntagent.app.sweep;

import com.jobhuntagent.domain.ApplyMethod;

/**
 * What only the page of a job tells. {@code applyHere} is false if one has to apply on
 * another site, and null if the page does not say.
 */
record JobDetails(String description, Boolean applyHere, ApplyMethod applyMethod) {
}
