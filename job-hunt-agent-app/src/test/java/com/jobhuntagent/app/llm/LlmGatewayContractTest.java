package com.jobhuntagent.app.llm;

import com.jobhuntagent.domain.LlmOutcome;
import com.jobhuntagent.domain.LlmTask;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** What every provider has to do. The subclasses put a stand-in where the model would be. */
abstract class LlmGatewayContractTest {

	/** Has what is hard to pass on: quotes, a backslash, spaces and letters outside ASCII. */
	static final String SCHEMA = """
			{"type":"object","properties":{"score":{"type":"integer","description":"say \\"ten\\" – für ₹"}}}""";

	static final JsonMapper JSON = JsonMapper.builder().build();

	enum Situation {

		ANSWERS, SIGNED_OUT, LIMIT_REACHED, BROKEN, EMPTY

	}

	/** A gateway whose provider is in the given situation. */
	abstract LlmGateway gateway(Situation situation) throws Exception;

	@Test
	void returnsTextAndCountsTokens() throws Exception {
		LlmReply reply = gateway(Situation.ANSWERS).call("some-model", LlmRequest.text(LlmTask.DRAFT, "Grüße, \"₹\"?"));

		assertThat(reply.text()).isEqualTo("Hello – ₹");
		assertThat(reply.inputTokens()).isEqualTo(12);
		assertThat(reply.outputTokens()).isEqualTo(5);
		assertThat(reply.costUsd()).isNotNegative();
	}

	@Test
	void returnsJsonWhenAskedForIt() throws Exception {
		LlmReply reply = gateway(Situation.ANSWERS).call("some-model",
				LlmRequest.json(LlmTask.SCORE, "How good?", SCHEMA));

		assertThat(JSON.readTree(reply.text()).get("score").asInt()).isEqualTo(7);
	}

	@Test
	void anUnusableAnswerIsAFailure() {
		assertOutcome(Situation.BROKEN, LlmOutcome.FAILED);
		assertOutcome(Situation.EMPTY, LlmOutcome.FAILED);
	}

	void assertOutcome(Situation situation, LlmOutcome outcome) {
		assertThatExceptionOfType(LlmException.class)
			.isThrownBy(() -> gateway(situation).call("some-model", LlmRequest.text(LlmTask.DRAFT, "Hi")))
			.satisfies(ex -> assertThat(ex.outcome()).isEqualTo(outcome))
			.withMessageNotContaining("secret-key");
	}

}
