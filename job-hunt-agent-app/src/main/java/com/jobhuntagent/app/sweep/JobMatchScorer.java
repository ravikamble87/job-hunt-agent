package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.RunEvents;

/** Says how well a job fits the candidate. */
public interface JobMatchScorer {

	/** @throws InterruptedException if the sweep was stopped while a model was thinking */
	JobScore score(FoundJob job, RunEvents events) throws InterruptedException;

}
