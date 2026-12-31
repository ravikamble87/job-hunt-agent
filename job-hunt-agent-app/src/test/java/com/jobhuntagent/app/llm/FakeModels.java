package com.jobhuntagent.app.llm;

import java.math.BigDecimal;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.jobhuntagent.domain.LlmProvider;

import org.springframework.beans.factory.config.BeanPostProcessor;

/** Puts an invented model in the place of every provider, so that no test of the whole app asks a real one. */
public class FakeModels implements BeanPostProcessor {

	@Override
	public Object postProcessAfterInitialization(Object bean, String beanName) {
		return (bean instanceof LlmGateway gateway) ? new Fake(gateway.provider()) : bean;
	}

	private record Fake(LlmProvider provider) implements LlmGateway {

		@Override
		public LlmReply call(String model, LlmRequest request) {
			return new LlmReply(switch (request.task()) {
				case SCORE -> "{\"reason\": \"It fits.\", \"score\": 9}";
				case EXTRACT -> """
						{"offersJob": true, "author": "RECRUITER", "company": "Umbrella", "role": "Java Tech Lead", "stack": "Java", "location": "Pune"}""";
				case RESEARCH -> """
						{"companies": [{"name": "Initrode", "bucket": "TARGET_IMMEDIATELY", "signalScore": 8,
						 "signals": [{"category": "S", "description": "A new office", "sourceUrl": "https://initrode.test/news"}]}]}""";
				case DRAFT -> "Hello, is this role still open: " + roles(request.prompt()) + "? I work with Java.";
				case VERIFY -> "{\"problems\": [], \"acceptable\": true}";
			}, 10, 10, BigDecimal.ZERO);
		}

		private static String roles(String prompt) {
			String line = prompt.lines().filter(it -> it.startsWith("It is about")).findFirst().orElseThrow();
			return Pattern.compile("\"([^\"]+)\"").matcher(line).results().map(match -> match.group(1)).collect(Collectors.joining(" and "));
		}

	}

}
