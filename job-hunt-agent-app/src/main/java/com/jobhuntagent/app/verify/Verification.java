package com.jobhuntagent.app.verify;

import java.util.List;

import com.jobhuntagent.domain.Verdict;

/** {@code problems} are sentences for the user, and for the model that has to do it again. */
public record Verification(Verdict verdict, List<String> problems) {

	public boolean failed() {
		return verdict == Verdict.FAILED;
	}

	/** One text, or null without problems. */
	public String warning() {
		return problems.isEmpty() ? null : String.join(" ", problems);
	}

}
