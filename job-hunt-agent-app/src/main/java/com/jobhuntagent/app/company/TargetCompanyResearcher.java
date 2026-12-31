package com.jobhuntagent.app.company;

import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.run.AgentStoppedException;

/** Finds companies that are likely to need somebody like the user. */
public interface TargetCompanyResearcher {

	/** Saves them, with what makes them interesting. Returns how many there are. */
	int research(long runId, Progress progress) throws AgentStoppedException, InterruptedException;

}
