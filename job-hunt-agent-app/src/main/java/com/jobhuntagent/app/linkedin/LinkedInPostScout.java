package com.jobhuntagent.app.linkedin;

import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.run.AgentStoppedException;

/** Finds posts in which somebody says that they are hiring. */
interface LinkedInPostScout {

	/** Saves each hiring post at once, with its author and its job. Returns how many there are. */
	int scout(long runId, Progress progress) throws AgentStoppedException, InterruptedException;

}
