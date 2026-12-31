package com.jobhuntagent.domain;

/**
 * PROPOSED waits for the user, APPROVED for the sender. SENDING is only between the click and its
 * result. SENT waits for a reply; DONE needs nothing more. CLOSED: no reply came.
 */
public enum ActionStatus {
	PROPOSED, APPROVED, SENDING, SENT, DONE, FAILED, REJECTED, CLOSED
}
