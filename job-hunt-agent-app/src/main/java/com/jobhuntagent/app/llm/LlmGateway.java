package com.jobhuntagent.app.llm;

import com.jobhuntagent.domain.LlmProvider;

/**
 * Sends one request to one provider, and nothing else: no logging, no limits, no choice of
 * model. Only {@link LlmClient} may call it, because that is where these happen.
 */
interface LlmGateway {

	LlmProvider provider();

	/** False if the provider is not set up at all, such as Gemini without a key. */
	default boolean configured() {
		return true;
	}

	/** True if each call costs money. A subscription that is paid anyway does not count. */
	default boolean paid() {
		return false;
	}

	/**
	 * Waits for the answer.
	 * @throws LlmException for every way in which there can be no usable answer
	 * @throws InterruptedException if the step was stopped; the call is then cancelled
	 */
	LlmReply call(String model, LlmRequest request) throws LlmException, InterruptedException;

}
