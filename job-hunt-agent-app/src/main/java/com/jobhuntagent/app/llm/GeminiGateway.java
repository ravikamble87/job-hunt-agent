package com.jobhuntagent.app.llm;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jobhuntagent.app.settings.LlmSettings;
import com.jobhuntagent.domain.LlmOutcome;
import com.jobhuntagent.domain.LlmProvider;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Google's Gemini on its free tier. Plain HTTP instead of the Spring AI starter, which does
 * not start without a key, while here the key is optional.
 */
class GeminiGateway implements LlmGateway {

	static final String BASE_URL = "https://generativelanguage.googleapis.com";

	private final LlmSettings.Gemini settings;

	private final RestClient restClient;

	private final JsonMapper jsonMapper;

	GeminiGateway(LlmSettings.Gemini settings, RestClient restClient, JsonMapper jsonMapper) {
		this.settings = settings;
		this.restClient = restClient;
		this.jsonMapper = jsonMapper;
	}

	@Override
	public LlmProvider provider() {
		return LlmProvider.GEMINI;
	}

	@Override
	public boolean configured() {
		return settings.enabled();
	}

	@Override
	public LlmReply call(String model, LlmRequest request) throws LlmException, InterruptedException {
		if (!request.tools().isEmpty()) {
			throw new LlmException(LlmOutcome.FAILED, "Gemini is not set up to search the web.");
		}
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", request.prompt())))));
		if (request.jsonSchema() != null) {
			body.put("generationConfig", Map.of("responseMimeType", "application/json", "responseJsonSchema",
					jsonMapper.readTree(request.jsonSchema())));
		}
		JsonNode response;
		try {
			// The key goes into a header: an address ends up in logs and error messages.
			String json = restClient.post()
				.uri("/v1beta/models/{model}:generateContent", model)
				.header("x-goog-api-key", settings.apiKey())
				.contentType(MediaType.APPLICATION_JSON)
				.body(jsonMapper.writeValueAsString(body))
				.retrieve()
				.body(String.class);
			response = jsonMapper.readTree((json != null) ? json : "{}");
		}
		catch (RestClientResponseException ex) {
			throw failure(ex);
		}
		catch (RestClientException ex) {
			if (Thread.interrupted()) {
				throw new InterruptedException();
			}
			throw new LlmException(LlmOutcome.FAILED, "Gemini could not be reached.", ex);
		}
		StringBuilder text = new StringBuilder();
		response.path("candidates").path(0).path("content").path("parts")
			.forEach(part -> text.append(part.path("text").asString("")));
		if (text.isEmpty()) {
			throw new LlmException(LlmOutcome.FAILED, "Gemini gave an empty answer.");
		}
		JsonNode usage = response.path("usageMetadata");
		return new LlmReply(text.toString(), usage.path("promptTokenCount").asInt(0),
				usage.path("candidatesTokenCount").asInt(0) + usage.path("thoughtsTokenCount").asInt(0),
				BigDecimal.ZERO);
	}

	private static LlmException failure(RestClientResponseException ex) {
		int status = ex.getStatusCode().value();
		if (status == 429) {
			return new LlmException(LlmOutcome.LIMIT_REACHED, "The free limit of Gemini is reached.");
		}
		// A wrong key is a 400 with this reason, not a 401.
		if (status == 401 || status == 403 || ex.getResponseBodyAsString().contains("API_KEY_INVALID")) {
			return new LlmException(LlmOutcome.SIGNED_OUT, "Gemini does not accept the key in private/config/secrets.yaml.");
		}
		return new LlmException(LlmOutcome.FAILED, "Gemini could not answer (error " + status + ").");
	}

}
