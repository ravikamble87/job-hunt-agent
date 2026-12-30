package com.jobhuntagent.app.llm;

import java.math.BigDecimal;

import com.jobhuntagent.domain.LlmOutcome;
import com.jobhuntagent.domain.LlmProvider;

import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.api.OllamaChatOptions;

/** A model on this machine, through Spring AI. Free and private, but less capable. */
class OllamaGateway implements LlmGateway {

	/** Ollama silently cuts off longer prompts, and its default is too short for a job description. */
	private static final int CONTEXT_TOKENS = 8192;

	private final ChatModel chatModel;

	OllamaGateway(ChatModel chatModel) {
		this.chatModel = chatModel;
	}

	@Override
	public LlmProvider provider() {
		return LlmProvider.OLLAMA;
	}

	@Override
	public LlmReply call(String model, LlmRequest request) throws LlmException, InterruptedException {
		if (!request.tools().isEmpty()) {
			throw new LlmException(LlmOutcome.FAILED, "The local model cannot search the web.");
		}
		OllamaChatOptions.Builder options = OllamaChatOptions.builder();
		options.model(model);
		// The same question should get the same score tomorrow.
		options.temperature(0.0);
		options.numCtx(CONTEXT_TOKENS);
		if (request.jsonSchema() != null) {
			options.outputSchema(request.jsonSchema());
		}
		ChatResponse response;
		try {
			response = chatModel.call(new Prompt(request.prompt(), options.build()));
		}
		catch (RuntimeException ex) {
			if (Thread.interrupted()) {
				throw new InterruptedException();
			}
			throw new LlmException(LlmOutcome.FAILED,
					"The local model did not answer. Is Ollama running, with the model " + model + "?", ex);
		}
		String text = (response.getResult() != null) ? response.getResult().getOutput().getText() : null;
		if (text == null || text.isBlank()) {
			throw new LlmException(LlmOutcome.FAILED, "The local model gave an empty answer.");
		}
		Usage usage = response.getMetadata().getUsage();
		return new LlmReply(text, usage.getPromptTokens(), usage.getCompletionTokens(), BigDecimal.ZERO);
	}

}
