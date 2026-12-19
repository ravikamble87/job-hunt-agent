package com.jobhuntagent.app.tracker;

/** The tracker could not be read at all; nothing was imported. */
class TrackerFileException extends RuntimeException {

	enum Reason {

		MISSING, LOCKED, INVALID

	}

	private final Reason reason;

	TrackerFileException(Reason reason, String message) {
		this(reason, message, null);
	}

	TrackerFileException(Reason reason, String message, Throwable cause) {
		super(message, cause);
		this.reason = reason;
	}

	Reason reason() {
		return reason;
	}

}
