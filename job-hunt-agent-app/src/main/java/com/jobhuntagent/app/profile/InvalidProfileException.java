package com.jobhuntagent.app.profile;

import java.util.List;

/** Lists every problem found, so the files can be fixed in one go. */
class InvalidProfileException extends RuntimeException {

	InvalidProfileException(List<String> problems) {
		super("The candidate profile cannot be used:\n- " + String.join("\n- ", problems));
	}

	InvalidProfileException(String problem) {
		this(List.of(problem));
	}

}
