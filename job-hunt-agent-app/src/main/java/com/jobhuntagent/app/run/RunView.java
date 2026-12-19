package com.jobhuntagent.app.run;

import java.time.Instant;
import java.time.LocalDate;

import com.jobhuntagent.domain.RunMode;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.TriggerType;

/** A run as shown to the user. {@code errorMessage} says why it is FAILED or PARTIAL. */
record RunView(long id, LocalDate runDate, RunMode mode, TriggerType triggerType, RunStatus status, Instant startedAt,
		Instant deadlineAt, Instant finishedAt, String errorMessage) {
}
