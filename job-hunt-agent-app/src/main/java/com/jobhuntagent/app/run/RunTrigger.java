package com.jobhuntagent.app.run;

import com.jobhuntagent.domain.RunMode;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;

/**
 * Starts the daily run, at most once per business date (Asia/Kolkata). Safe to call
 * concurrently: one caller starts the run, the others get its id back as skipped.
 */
public interface RunTrigger {

	RunTriggerResult trigger(TriggerType type, RunMode mode);

}
