package com.jobhuntagent.app.run;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.jobhuntagent.app.run.AgentRuns.AgentRun;
import com.jobhuntagent.domain.Phase;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.TriggerType;

/** A run with everything in it. */
record RunView(long id, LocalDate runDate, TriggerType triggerType, RunStatus status, Instant startedAt,
		Instant deadlineAt, Instant finishedAt, String errorMessage, List<PhaseView> phases, List<AgentRun> agents) {

	record PhaseView(Phase phase, RunStatus status, String message, int attempt, Instant startedAt, Instant deadlineAt,
			Instant finishedAt) {
	}

}
