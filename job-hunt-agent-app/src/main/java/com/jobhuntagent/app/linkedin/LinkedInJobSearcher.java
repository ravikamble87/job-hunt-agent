package com.jobhuntagent.app.linkedin;

import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.run.AgentStoppedException;

/** Looks for open roles at one company. */
interface LinkedInJobSearcher {

	/** Saves and scores the roles that fit. Returns how many there are. */
	int search(LinkedInBrowser.Visit visit, String company, long runId, Progress progress)
			throws AgentStoppedException, InterruptedException;

}
