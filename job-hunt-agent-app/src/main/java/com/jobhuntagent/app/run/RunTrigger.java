package com.jobhuntagent.app.run;

import com.jobhuntagent.domain.RunMode;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;

/**
 * Claims the daily run, at most once per business date (Asia/Kolkata). Safe to call
 * concurrently: one caller gets the run, the others get its id back as skipped.
 * <p>
 * A MANUAL trigger also resumes today's run when it is FAILED, PARTIAL, or still RUNNING
 * after its deadline. A resumed run keeps its id and its original mode. LOGON and SCHEDULE
 * never touch a day that already has a run.
 */
public interface RunTrigger {

	RunTriggerResult trigger(TriggerType type, RunMode mode);

}
