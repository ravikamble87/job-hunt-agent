package com.jobhuntagent.domain;

/**
 * RESERVED: the agent is applying right now. UNCONFIRMED: it may have applied, but the portal
 * did not say so; such a job is never tried again by itself.
 */
public enum ClaimStatus {
	RESERVED, APPLIED, UNCONFIRMED
}
