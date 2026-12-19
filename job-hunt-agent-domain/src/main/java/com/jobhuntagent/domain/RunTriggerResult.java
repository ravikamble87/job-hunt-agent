package com.jobhuntagent.domain;

import java.time.LocalDate;

/**
 * Outcome of a trigger call. When the run was skipped, {@code runId} is the id of the
 * run that already holds the day. {@code resumed} is true when this call restarted an
 * unfinished run instead of creating one.
 */
public record RunTriggerResult(Long runId, LocalDate runDate, RunStatus status, boolean resumed) {

    /** True when the caller now has to execute the run, whether new or resumed. */
    public boolean started() {
        return status == RunStatus.RUNNING;
    }
}
