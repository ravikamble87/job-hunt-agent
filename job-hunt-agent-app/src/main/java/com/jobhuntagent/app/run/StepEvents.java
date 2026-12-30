package com.jobhuntagent.app.run;

import com.jobhuntagent.app.run.RunRepository.Attempt;
import com.jobhuntagent.app.run.RunRepository.AttemptLostException;
import com.jobhuntagent.domain.DailyStep;
import com.jobhuntagent.domain.RunEventKind;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The events of one step in one attempt. */
class StepEvents extends RecordedEvents {

	private static final Logger log = LoggerFactory.getLogger(StepEvents.class);

	private final RunEventJournal journal;

	private final Attempt attempt;

	private final DailyStep step;

	StepEvents(RunEventJournal journal, Attempt attempt, DailyStep step) {
		this.journal = journal;
		this.attempt = attempt;
		this.step = step;
	}

	@Override
	protected void append(RunEventKind kind, String message, Object detail) {
		try {
			journal.appendNow(attempt, step, kind, message, detail);
		}
		catch (AttemptLostException ex) {
			log.debug("Dropped an event: {}", ex.getMessage());
		}
		catch (RuntimeException ex) {
			// Only the type: the message of a database error can repeat the content of the row.
			log.warn("An event of kind {} of run {} was not stored: {}", kind, attempt.runId(), ex.getClass().getName());
		}
	}

}
