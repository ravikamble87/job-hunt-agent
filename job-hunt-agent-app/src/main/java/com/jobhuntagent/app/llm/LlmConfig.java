package com.jobhuntagent.app.llm;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

import com.jobhuntagent.app.settings.LlmSettings;
import com.jobhuntagent.app.settings.PathSettings;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
class LlmConfig {

	@Bean
	LlmGateway claudeGateway(LlmSettings settings, PathSettings paths, JsonMapper jsonMapper) {
		return new ClaudeCliGateway(List.of(settings.claude().command()), settings.claude(), paths.agentWorkFolder(),
				jsonMapper);
	}

	@Bean
	LlmGateway ollamaGateway(OllamaChatModel chatModel) {
		return new OllamaGateway(chatModel);
	}

	@Bean
	LlmGateway geminiGateway(LlmSettings settings, JsonMapper jsonMapper) {
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
		requests.setReadTimeout(Duration.ofMinutes(2));
		return new GeminiGateway(settings.gemini(),
				RestClient.builder().baseUrl(GeminiGateway.BASE_URL).requestFactory(requests).build(), jsonMapper);
	}

}
