package com.jobhuntagent.app.llm;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import com.jobhuntagent.app.settings.LlmSettings;
import com.jobhuntagent.domain.LlmTask;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * One tiny question to each real model, to notice when a provider changes its format. Each
 * test is skipped where its model is not available, so on the build server all of them are.
 */
@Execution(ExecutionMode.CONCURRENT)
class LlmGatewaySmokeTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private static final LlmRequest QUESTION = LlmRequest.json(LlmTask.EXTRACT, "What is 3 plus 4?",
			"{\"type\":\"object\",\"properties\":{\"sum\":{\"type\":\"integer\"}},\"required\":[\"sum\"]}");

	@Test
	void claude(@TempDir Path folder) throws Exception {
		assumeTrue(claudeIsSignedIn(), "Claude is not installed or not signed in");

		assertAnswers(new ClaudeCliGateway(List.of("claude"),
				new LlmSettings.Claude(true, "claude", "sonnet", 1, new BigDecimal("0.10"), Duration.ofSeconds(60), Duration.ofSeconds(60)), folder,
				JSON), "haiku");
	}

	@Test
	void ollama() throws Exception {
		String url = "http://localhost:11434";
		String model = "qwen2.5:7b";
		assumeTrue(ollamaHas(url, model), "Ollama is not running or has no " + model);

		assertAnswers(new OllamaGateway(
				OllamaChatModel.builder().ollamaApi(OllamaApi.builder().baseUrl(url).build()).build()), model);
	}

	@Test
	void gemini() throws Exception {
		String key = System.getenv("JOBHUNT_LLM_GEMINI_APIKEY");
		String model = System.getenv("JOBHUNT_LLM_GEMINI_MODEL");
		assumeTrue(key != null && model != null, "No Gemini key and model in the environment");

		assertAnswers(new GeminiGateway(new LlmSettings.Gemini(true, key, model), RestClient.create(GeminiGateway.BASE_URL),
				JSON), model);
	}

	private static void assertAnswers(LlmGateway gateway, String model) throws Exception {
		LlmReply reply = gateway.call(model, QUESTION);

		assertThat(JSON.readTree(reply.text()).get("sum").asInt()).isEqualTo(7);
		assertThat(reply.inputTokens()).isPositive();
		assertThat(reply.outputTokens()).isPositive();
	}

	private static boolean claudeIsSignedIn() throws InterruptedException {
		try {
			Process process = new ProcessBuilder("claude", "auth", "status")
				.redirectOutput(ProcessBuilder.Redirect.DISCARD)
				.redirectError(ProcessBuilder.Redirect.DISCARD)
				.start();
			boolean ended = process.waitFor(20, TimeUnit.SECONDS);
			process.destroyForcibly();
			return ended && process.exitValue() == 0;
		}
		catch (IOException ex) {
			return false;
		}
	}

	private static boolean ollamaHas(String url, String model) throws InterruptedException {
		try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()) {
			HttpRequest request = HttpRequest.newBuilder(URI.create(url + "/api/tags")).timeout(Duration.ofSeconds(5)).build();
			return client.send(request, HttpResponse.BodyHandlers.ofString()).body().contains("\"" + model + "\"");
		}
		catch (IOException ex) {
			return false;
		}
	}

}
