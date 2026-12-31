package com.jobhuntagent.app.linkedin;

import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.run.AgentStoppedException;

/** Finds people at one company who could help: a recruiter, a hiring manager or an engineering lead. */
interface LinkedInContactFinder {

	/** Saves them. Returns how many there are. */
	int find(LinkedInBrowser.Visit visit, String company, Progress progress) throws AgentStoppedException, InterruptedException;

}
