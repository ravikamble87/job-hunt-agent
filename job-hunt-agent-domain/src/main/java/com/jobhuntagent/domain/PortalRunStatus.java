package com.jobhuntagent.domain;

/** STOPPED: the portal wants something from the user, such as a sign-in. FAILED: something broke. */
public enum PortalRunStatus {
	RUNNING, DONE, STOPPED, FAILED
}
