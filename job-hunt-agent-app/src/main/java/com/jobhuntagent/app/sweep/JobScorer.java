package com.jobhuntagent.app.sweep;

/** Says how well a job fits the candidate. */
interface JobScorer {

	/** @throws InterruptedException if the sweep was stopped while a model was thinking */
	JobScore score(FoundJob job, SweepContext context) throws InterruptedException;

}
