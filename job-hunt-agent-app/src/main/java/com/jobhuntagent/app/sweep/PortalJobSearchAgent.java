package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentStoppedException;
import java.util.List;
import java.util.Optional;

/** Knows the pages of one portal. Everything that is the same for all portals is in {@link PortalSearch}. */
interface PortalJobSearchAgent {

	/** The name of the portal in the settings. */
	String portal();

	/** The fresh jobs for one search text, best match first as the portal sees it. May be empty. */
	List<FoundJob> search(PortalTab tab, String portalUrl, String query)
			throws AgentStoppedException, InterruptedException;

	/** Reads the page of a job. Empty if there is no job on it, for example because it is closed. */
	Optional<JobDetails> read(PortalTab tab, FoundJob job) throws AgentStoppedException, InterruptedException;

}
