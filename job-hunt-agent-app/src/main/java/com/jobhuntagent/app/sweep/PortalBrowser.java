package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentStoppedException;

/** The browser that visits the portals. */
public interface PortalBrowser {

	/** The tab only opens pages of this portal. */
	PortalTab openTab(String portalUrl) throws AgentStoppedException, InterruptedException;

	ApplyTab openTabToApply(String portalUrl) throws AgentStoppedException, InterruptedException;

}
