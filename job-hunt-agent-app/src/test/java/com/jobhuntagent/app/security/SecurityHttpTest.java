package com.jobhuntagent.app.security;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import com.jobhuntagent.app.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What only shows over real HTTP. Keep MockMvc's csrf() out of this class: it replaces the
 * token storage in the filter chain for every test that shares the application context.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class SecurityHttpTest {

	private final String baseUrl;

	@Autowired
	SecurityHttpTest(@Value("${local.server.port}") int port) {
		this.baseUrl = "http://127.0.0.1:" + port;
	}

	@Test
	void healthIsPublicWithoutDetails() throws Exception {
		HttpResponse<String> response = send(request("/actuator/health"));

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("UP").doesNotContain("PostgreSQL");
	}

	@Test
	void rejectedCallGetsACsrfCookieForThePageButNoSession() throws Exception {
		HttpResponse<String> response = send(request("/api/profile"));
		List<String> cookies = response.headers().allValues("Set-Cookie");

		assertThat(response.statusCode()).isEqualTo(401);
		// The start page has to read the cookie, so it must not be HttpOnly.
		assertThat(cookies).singleElement().asString().startsWith("XSRF-TOKEN=").doesNotContainIgnoringCase("HttpOnly");
	}

	@Test
	void writingWithoutLoginAndCsrfTokenReturns401() throws Exception {
		HttpResponse<String> response = send(
				request("/api/import/tracker").POST(HttpRequest.BodyPublishers.noBody()));

		assertThat(response.statusCode()).isEqualTo(401);
	}

	// MockMvc does not forward errors to the error page, where a 401 could replace them.
	@Test
	void errorsOfAuthorisedCallsStayVisible() throws Exception {
		HttpResponse<String> response = send(request("/api/runs/trigger?type=NOPE")
			.header(TriggerTokenFilter.HEADER, "test-token-test-token-test-token")
			.POST(HttpRequest.BodyPublishers.noBody()));

		assertThat(response.statusCode()).isEqualTo(400);
	}

	private HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create(baseUrl + path));
	}

	private static HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
		try (HttpClient client = HttpClient.newHttpClient()) {
			return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
		}
	}

}
