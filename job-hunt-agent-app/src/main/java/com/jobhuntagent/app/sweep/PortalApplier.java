package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentStoppedException;
import java.util.function.Function;

import com.jobhuntagent.app.answers.ScreeningAnswers.Answer;
import com.jobhuntagent.app.answers.ScreeningQuestion;
import com.jobhuntagent.app.run.RunEvents;

/**
 * Applies on one portal. Two steps, because the job is claimed between them: whatever goes
 * wrong in {@link #prepare} has certainly sent nothing, and whatever goes wrong in
 * {@link #submit} may have.
 */
interface PortalApplier {

	/** The name of the portal in the settings. */
	String portal();

	/**
	 * Opens the page of the job and clicks nothing.
	 * @throws AgentStoppedException also if the user is not signed in
	 */
	Preparation prepare(ApplyTab tab, String url) throws AgentStoppedException, InterruptedException;

	/** Applies to the job whose page is open. */
	Result submit(ApplyTab tab, String url, Function<ScreeningQuestion, Answer> answers, RunEvents events)
			throws AgentStoppedException, InterruptedException;

	sealed interface Preparation {
	}

	record Ready() implements Preparation {
	}

	sealed interface Result {
	}

	/** Seen on the page, not assumed. */
	record Applied() implements Preparation, Result {
	}

	/** Certainly nothing was sent. The reason is for the user. */
	record LeftToUser(String reason) implements Preparation, Result {
	}

	/** Perhaps something was sent. */
	record Unclear(String reason) implements Result {
	}

}
