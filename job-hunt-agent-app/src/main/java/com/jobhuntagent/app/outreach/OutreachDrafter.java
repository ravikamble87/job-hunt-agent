package com.jobhuntagent.app.outreach;

import java.util.List;

import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.domain.ActionType;

/** Writes a first message to a person. It only writes: sending needs the approval of the user. */
interface OutreachDrafter {

	ActionType type();

	/** About all of these jobs at once; there is always at least one, and all are at one company. */
	Draft draft(Contact contact, List<OutreachJob> jobs, RunEvents events) throws InterruptedException;

}
