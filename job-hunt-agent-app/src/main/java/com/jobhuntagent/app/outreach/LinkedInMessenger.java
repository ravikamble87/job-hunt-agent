package com.jobhuntagent.app.outreach;

import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.run.AgentStoppedException;

/**
 * Writes to one person on LinkedIn. Only for texts that the user has approved.
 * An {@link AgentStoppedException} or an interrupt means that nothing was sent; whatever goes
 * wrong after the last click is {@link Delivery.Unclear}.
 */
public interface LinkedInMessenger {

	boolean enabled();

	Delivery invite(Contact contact, String note, Progress progress) throws AgentStoppedException, InterruptedException;

	Delivery message(Contact contact, String text, Progress progress) throws AgentStoppedException, InterruptedException;

}
