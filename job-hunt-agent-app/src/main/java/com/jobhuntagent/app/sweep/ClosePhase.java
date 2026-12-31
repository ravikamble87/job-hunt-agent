package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.run.PhaseWork;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.Phase;

import org.springframework.stereotype.Component;

/** Phase 5: puts everything into the Excel file of the day. */
@Component
class ClosePhase implements PhaseWork {

	private final AgentRunner runner;

	private final TrackerCopy trackerCopy;

	ClosePhase(AgentRunner runner, TrackerCopy trackerCopy) {
		this.runner = runner;
		this.trackerCopy = trackerCopy;
	}

	@Override
	public Phase phase() {
		return Phase.CLOSE_AND_EXPORT;
	}

	@Override
	public Result run(Context context) throws InterruptedException {
		AgentRunner.Outcome outcome = runner.run(AgentRunner.FILES, AgentType.EXPORTER, context.runId(), progress -> {
			try {
				return "I wrote " + trackerCopy.write().getFileName() + ".";
			}
			catch (TrackerCopy.NotWrittenException ex) {
				throw new AgentStoppedException(ex.getMessage());
			}
		});
		return new Result(outcome.done(), outcome.message());
	}

}
