package com.jobhuntagent.app.verify;

import java.util.List;

import com.jobhuntagent.app.settings.LlmSettings;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.LlmTask;

/**
 * Something an agent made. {@code task} and {@code producer} are null if no model was involved.
 * {@code question} tells the other model what to look at; null if the rules are enough.
 */
public record Output(AgentType agent, String subject, LlmTask task, LlmSettings.Model producer, String text,
		List<Rule> rules, String question) {

	/** For what an agent did without a model, such as refreshing a profile. */
	public static Output ofWork(AgentType agent, String subject, String text, Rule... rules) {
		return new Output(agent, subject, null, null, text, List.of(rules), null);
	}

}
