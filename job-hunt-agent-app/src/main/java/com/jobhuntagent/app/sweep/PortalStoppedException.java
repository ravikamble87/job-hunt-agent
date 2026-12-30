package com.jobhuntagent.app.sweep;

/** The portal cannot go on without the user. The message tells them why. */
class PortalStoppedException extends Exception {

	PortalStoppedException(String message) {
		super(message);
	}

}
