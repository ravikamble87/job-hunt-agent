package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.settings.PortalSettings;

/** Keeps the profile of the user fresh on a portal, because recruiters see fresh profiles first. */
interface PortalRefreshAgent {

	/** False if nobody has described the profile page of this portal in the settings. */
	boolean canRefresh(PortalSettings portal);

	/**
	 * Returns what happened, for the user. It counts only if the page confirms it.
	 * @throws AgentStoppedException also if the page did not confirm it
	 */
	String refresh(PortalSettings portal, AgentRunner.Progress progress) throws AgentStoppedException, InterruptedException;

}
