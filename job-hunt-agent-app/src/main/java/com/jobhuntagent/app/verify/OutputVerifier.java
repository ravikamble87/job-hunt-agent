package com.jobhuntagent.app.verify;

import com.jobhuntagent.app.run.RunEvents;

/** Looks at the work of every agent before it counts. */
public interface OutputVerifier {

	/**
	 * Applies the rules, and if they are kept asks another model than the one that did the work.
	 * Each verdict is stored. A model that cannot be reached does not make the work wrong.
	 */
	Verification verify(Output output, RunEvents events) throws InterruptedException;

}
