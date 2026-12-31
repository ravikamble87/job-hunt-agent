package com.jobhuntagent.app.run;

/** The portal cannot go on without the user. The message tells them why. */
public class AgentStoppedException extends Exception {

	public AgentStoppedException(String message) {
		super(message);
	}

}
