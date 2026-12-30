package com.jobhuntagent.app.llm;

import java.io.IOException;

import com.jobhuntagent.domain.LlmProvider;
import com.jobhuntagent.domain.LlmTask;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class OllamaGatewayContractTest extends LlmGatewayContractTest {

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
		LlmGateway ollama = new OllamaGateway(
				OllamaChatModel.builder().ollamaApi(OllamaApi.builder().baseUrl(server.url()).build()).build());
		server.status = (situation == Situation.BROKEN) ? 404 : 200;
		return new LlmGateway() {

			@Override
			public LlmProvider provider() {
				return ollama.provider();
			}

			@Override
			public LlmReply call(String model, LlmRequest request) throws LlmException, InterruptedException {
				String text = (situation == Situation.EMPTY) ? ""
						: (request.jsonSchema() != null) ? "{\\\"score\\\":7}" : "Hello – ₹";
				server.reply = """
						{"model":"some-model","created_at":"2026-12-30T00:00:00Z","done":true,"done_reason":"stop",
						"message":{"role":"assistant","content":"%s"},"prompt_eval_count":12,"eval_count":5}"""
					.formatted(text);
				return ollama.call(model, request);
			}

		};
	}

	@Test
	void sendsTheModelTheSchemaAndALongerContext() throws Exception {
		gateway(Situation.ANSWERS).call("some-model", LlmRequest.json(LlmTask.SCORE, "How good?", SCHEMA));

		JsonNode body = JSON.readTree(server.request);
		assertThat(body.get("model").asString()).isEqualTo("some-model");
		assertThat(body.get("format")).isEqualTo(JSON.readTree(SCHEMA));
		assertThat(body.at("/options/num_ctx").asInt()).isEqualTo(8192);
		assertThat(body.at("/messages/0/content").asString()).isEqualTo("How good?");
	}

	@Test
	void cannotSearchTheWeb() {
		assertThatExceptionOfType(LlmException.class).isThrownBy(() -> gateway(Situation.ANSWERS).call("some-model",
				LlmRequest.text(LlmTask.RESEARCH, "Who?").withWebAccess()));
	}

}
