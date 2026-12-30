package com.jobhuntagent.app.answers;

import java.util.List;

/** Lists every problem found, so the file can be fixed in one go. */
class InvalidAnswersException extends RuntimeException {

	InvalidAnswersException(List<String> problems) {
		super("candidate-answers.yaml cannot be used:\n- " + String.join("\n- ", problems));
	}

}
