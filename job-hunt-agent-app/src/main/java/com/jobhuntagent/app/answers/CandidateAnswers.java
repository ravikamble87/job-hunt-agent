package com.jobhuntagent.app.answers;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Content of candidate-answers.yaml. Values are found by their place in the file, such as
 * "work.notice_period". All are text, exactly as the user wrote them.
 */
record CandidateAnswers(Map<String, List<String>> values, Map<String, Integer> skillYears) {

	static final CandidateAnswers NONE = new CandidateAnswers(Map.of(), Map.of());

	CandidateAnswers {
		values = Map.copyOf(values);
		// Keeps the order of the file, for messages.
		skillYears = Collections.unmodifiableMap(new LinkedHashMap<>(skillYears));
	}

	/** Empty if the user left it blank, which means: do not answer this. */
	Optional<String> value(String path) {
		return list(path).stream().findFirst();
	}

	/** For a value that is also in the settings. */
	CandidateAnswers withDefault(String path, String value) {
		if (value(path).isPresent()) {
			return this;
		}
		Map<String, List<String>> all = new LinkedHashMap<>(values);
		all.put(path, List.of(value));
		return new CandidateAnswers(all, skillYears);
	}

	List<String> list(String path) {
		return values.getOrDefault(path, List.of());
	}

	/** Personal data: never in a log. */
	@Override
	public String toString() {
		return "CandidateAnswers[" + values.size() + " values]";
	}

}
