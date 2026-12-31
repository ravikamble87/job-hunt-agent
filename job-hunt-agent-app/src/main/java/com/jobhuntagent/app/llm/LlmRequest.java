package com.jobhuntagent.app.llm;

import java.util.Set;

import com.jobhuntagent.domain.LlmTask;

/**
 * What to ask. With a {@code jsonSchema} the answer is JSON that follows it; without one
 * (null) it is plain text. {@code tools} are the web tools the model may use, normally none.
 */
public record LlmRequest(LlmTask task, String prompt, String jsonSchema, Set<String> tools) {

	public static final Set<String> WEB_TOOLS = Set.of("WebSearch", "WebFetch");

	public LlmRequest {
		tools = Set.copyOf(tools);
		// Prompts contain text from job pages. A model that could run commands or change files
		// would do what such a page tells it to.
		if (!WEB_TOOLS.containsAll(tools)) {
			throw new IllegalArgumentException("Only web tools are allowed: " + tools);
		}
	}

	public static LlmRequest text(LlmTask task, String prompt) {
		return new LlmRequest(task, prompt, null, Set.of());
	}

	public static LlmRequest json(LlmTask task, String prompt, String jsonSchema) {
		return new LlmRequest(task, prompt, jsonSchema, Set.of());
	}

	public LlmRequest withPrompt(String other) {
		return new LlmRequest(task, other, jsonSchema, tools);
	}

	public LlmRequest withWebAccess() {
		return new LlmRequest(task, prompt, jsonSchema, WEB_TOOLS);
	}

}
