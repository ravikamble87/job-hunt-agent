package com.jobhuntagent.app.run;

import java.time.Instant;
import java.time.LocalDate;

import com.jobhuntagent.domain.Phase;

/** What happens in one phase of the daily run. It must not need the result of another phase. */
public interface PhaseWork {

	record Context(long runId, LocalDate date, Instant deadline) {
	}

	/** {@code message} is for the user. Not {@code complete}: something could not be done, and a resume tries again. */
	record Result(boolean complete, String message) {

		public static Result complete(String message) {
			return new Result(true, message);
		}

		public static Result incomplete(String message) {
			return new Result(false, message);
		}

	}

	Phase phase();

	/**
	 * Saves what it finds at once, because it is interrupted when its time is up.
	 * @throws InterruptedException as soon as possible after the interrupt
	 */
	Result run(Context context) throws InterruptedException;

}
