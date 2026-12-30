package com.jobhuntagent.app.sweep;

/** The browser that visits the portals. */
interface PortalBrowser {

	/** The tab only opens pages of this portal. */
	PortalTab openTab(String portalUrl) throws PortalStoppedException, InterruptedException;

	ApplyTab openTabToApply(String portalUrl) throws PortalStoppedException, InterruptedException;

}
