package com.jobhuntagent.domain;

import java.time.LocalDate;

/**
 * Outcome of a trigger call. When the run was skipped, {@code runId} is the id of the
 * run that already holds the day.
 */
public record RunTriggerResult(Long runId, LocalDate runDate, RunStatus status) {

    public boolean started() {
        return status == RunStatus.RUNNING;
    }
}
