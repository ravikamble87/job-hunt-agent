package com.jobhuntagent.app.llm;

import java.io.IOException;

import com.jobhuntagent.app.settings.LlmSettings;
import com.jobhuntagent.domain.LlmOutcome;
import com.jobhuntagent.domain.LlmProvider;
import com.jobhuntagent.domain.LlmTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

class GeminiGatewayContractTest extends LlmGatewayContractTest {

	private FakeModelServer server;

	@BeforeEach
	void start() throws IOException {
		server = new FakeModelServer();
	}

	@AfterEach
	void stop() {
		server.close();
	}

	@Override
	LlmGateway gateway(Situation situation) {
		LlmGateway gemini = new GeminiGateway(new LlmSettings.Gemini(true, "secret-key", "some-model"),
				RestClient.create(server.url()), JSON);
		server.status = switch (situation) {
			case SIGNED_OUT -> 400;
			case LIMIT_REACHED -> 429;
			case BROKEN -> 500;
			default -> 200;
		};
		server.reply = switch (situation) {
			case ANSWERS -> null;
			case SIGNED_OUT -> "{\"error\":{\"details\":[{\"reason\":\"API_KEY_INVALID\"}]}}";
			default -> "{}";
		};
		if (situation != Situation.ANSWERS) {
			return gemini;
		}
		return new LlmGateway() {

			@Override
			public LlmProvider provider() {
				return gemini.provider();
			}

			@Override
			public LlmReply call(String model, LlmRequest request) throws LlmException, InterruptedException {
				String text = (request.jsonSchema() != null) ? "{\\\"score\\\":7}" : "Hello – ₹";
				server.reply = """
						{"candidates":[{"content":{"parts":[{"text":"%s"}]}}],
						"usageMetadata":{"promptTokenCount":12,"candidatesTokenCount":3,"thoughtsTokenCount":2}}"""
					.formatted(text);
				return gemini.call(model, request);
			}

		};
	}

	@Test
	void aWrongKeyAndLimitsAreRecognised() {
		assertOutcome(Situation.SIGNED_OUT, LlmOutcome.SIGNED_OUT);
		assertOutcome(Situation.LIMIT_REACHED, LlmOutcome.LIMIT_REACHED);
	}

	@Test
	void sendsTheSchemaAndKeepsTheKeyOutOfTheAddress() throws Exception {
		gateway(Situation.ANSWERS).call("some-model", LlmRequest.json(LlmTask.SCORE, "How good?", SCHEMA));

		JsonNode body = JSON.readTree(server.request);
		assertThat(body.at("/contents/0/parts/0/text").asString()).isEqualTo("How good?");
		assertThat(body.at("/generationConfig/responseJsonSchema")).isEqualTo(JSON.readTree(SCHEMA));
		assertThat(server.key).isEqualTo("secret-key");
		assertThat(server.path).isEqualTo("/v1beta/models/some-model:generateContent");
	}

	@Test
	void isOffWithoutAKey() {
		assertThat(new GeminiGateway(new LlmSettings.Gemini(false, null, "some-model"), RestClient.create(), JSON).configured())
			.isFalse();
	}

}
