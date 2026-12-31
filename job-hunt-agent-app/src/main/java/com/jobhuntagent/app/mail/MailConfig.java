package com.jobhuntagent.app.mail;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;

import com.jobhuntagent.app.settings.JobHuntSettings;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
class MailConfig {

	@Bean
	GmailConnection gmailConnection(JobHuntSettings settings, JsonMapper jsonMapper, Clock clock) {
		return new GmailConnection(settings.paths().configFolder().resolve("gmail-token.json"), settings.applicationEmail(),
				settings.login(), client(GmailConnection.TOKENS), client(GmailConnection.API), jsonMapper, clock);
	}

	@Bean
	MailSender mailSender(GmailConnection connection, JsonMapper jsonMapper) {
		return new GmailSender(connection, client(GmailConnection.API), jsonMapper);
	}

	static RestClient client(String address) {
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
		requests.setReadTimeout(Duration.ofSeconds(30));
		return RestClient.builder().baseUrl(address).requestFactory(requests).build();
	}

}
