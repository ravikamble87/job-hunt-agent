package com.jobhuntagent.app.run;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Scanner;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.run.RunRepository.Attempt;
import com.jobhuntagent.domain.DailyStep;
import com.jobhuntagent.domain.RunEventKind;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;

import static org.assertj.core.api.Assertions.assertThat;

/** The stream over real HTTP: only there do events arrive one by one. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class RunEventHttpTest {

	private static final String LOGIN_HEADER = "X-Test-Login";

	private final HttpClient client = HttpClient.newHttpClient();

	private final String baseUrl;

	private final JdbcClient jdbcClient;

	private final RunEventJournal journal;

	private final Clock clock;

	private final RunRepository repository;

	private Attempt attempt;

	@Autowired
	RunEventHttpTest(@Value("${local.server.port}") int port, JdbcClient jdbcClient, RunEventJournal journal,
			RunRepository repository, Clock clock) {
		this.baseUrl = "http://127.0.0.1:" + port;
		this.jdbcClient = jdbcClient;
		this.journal = journal;
		this.repository = repository;
		this.clock = clock;
	}

	@BeforeEach
	void insertRunWithTwoEvents() {
		jdbcClient.sql("DELETE FROM daily_run").update();
		long runId = jdbcClient.sql("""
				INSERT INTO daily_run (run_date, mode, trigger_type, status, deadline_at)
				VALUES (:today, 'FULL', 'MANUAL', 'RUNNING', now() + interval '30 minutes') RETURNING id
				""").param("today", BusinessTime.dateOf(clock.instant())).query(Long.class).single();
		attempt = repository.findAttempt(runId);
		say("one");
		say("two");
	}

	@AfterEach
	void cleanUp() {
		client.shutdownNow();
		jdbcClient.sql("DELETE FROM daily_run").update();
	}

	@Test
	void streamReplaysStoredEventsAndContinuesLive() throws Exception {
		try (Scanner stream = openStream(request(eventsPath() + "/stream"))) {
			assertThat(nextEvent(stream)).contains("id:1", "\"message\":\"one\"", "\"kind\":\"SAY\"");
			assertThat(nextEvent(stream)).contains("id:2", "\"message\":\"two\"");

			say("live");

			assertThat(nextEvent(stream)).contains("id:3", "\"message\":\"live\"");
		}
	}

	@Test
	void reconnectingBrowserGetsOnlyWhatItMissed() throws Exception {
		try (Scanner stream = openStream(request(eventsPath() + "/stream?after=0").header("Last-Event-ID", "1"))) {
			assertThat(nextEvent(stream)).contains("id:2");
		}
	}

	@Test
	void eventsAsJsonHonourAfter() throws Exception {
		HttpResponse<String> response = send(request(eventsPath() + "?after=1"));

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("two").doesNotContain("one");
	}

	@Test
	void unknownRunReturns404() throws Exception {
		assertThat(send(request("/api/runs/-1/events")).statusCode()).isEqualTo(404);
		assertThat(send(request("/api/runs/-1/events/stream").header("Accept", "text/event-stream")).statusCode())
			.isEqualTo(404);
	}

	@Test
	void withoutLoginEventsReturn401() throws Exception {
		for (String path : new String[] { eventsPath(), eventsPath() + "/stream" }) {
			HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path));
			assertThat(send(request).statusCode()).isEqualTo(401);
			assertThat(send(request.header("X-Run-Trigger-Token", "test-token-test-token-test-token")).statusCode())
				.isEqualTo(401);
		}
	}

	@Test
	void todayLeadsToTheViewerOfTodaysRun() throws Exception {
		assertThat(send(request("/run/today")).headers().firstValue("Location"))
			.hasValueSatisfying(page -> assertThat(page).endsWith("/run.html?id=" + attempt.runId()));

		jdbcClient.sql("DELETE FROM daily_run").update();
		assertThat(send(request("/run/today")).headers().firstValue("Location"))
			.hasValueSatisfying(page -> assertThat(page).endsWith("/run.html"));
	}

	@Test
	void pagesAndTheirFilesAreServed() throws Exception {
		for (String path : new String[] { "/", "/jobs.html", "/tools.html" }) {
			assertThat(send(request(path)).body()).contains("/app.js", "/app.css").doesNotContain("innerHTML");
		}
		assertThat(send(request("/app.js")).body()).contains("X-XSRF-TOKEN").doesNotContain("innerHTML =");
		assertThat(send(request("/app.css")).statusCode()).isEqualTo(200);
	}

	@Test
	void viewerAndItsStepTextsAreServed() throws Exception {
		assertThat(send(request("/run.html")).body()).contains("EventSource").doesNotContain("innerHTML");
		assertThat(send(request("/api/steps")).body()).contains(DailyStep.STATUS_CHECK.friendlyName(),
				DailyStep.NEXT_STEPS.explanation());
	}

	private void say(String message) {
		journal.append(attempt, DailyStep.CONNECTIONS, RunEventKind.SAY, message, null);
	}

	private String eventsPath() {
		return "/api/runs/" + attempt.runId() + "/events";
	}

	private HttpRequest.Builder request(String path) {
		return HttpRequest.newBuilder(URI.create(baseUrl + path)).header(LOGIN_HEADER, "yes");
	}

	private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
		return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
	}

	private Scanner openStream(HttpRequest.Builder request) throws IOException, InterruptedException {
		HttpResponse<InputStream> response = client.send(request.timeout(Duration.ofSeconds(10)).build(),
				HttpResponse.BodyHandlers.ofInputStream());
		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
				type -> assertThat(type).startsWith("text/event-stream"));
		// Events end with an empty line.
		return new Scanner(response.body(), StandardCharsets.UTF_8).useDelimiter("\n\n");
	}

	/** On another thread, so that a missing event fails the test instead of blocking it. */
	private static String nextEvent(Scanner stream) throws Exception {
		return CompletableFuture.supplyAsync(() -> {
			String event = stream.next();
			// Lines starting with a colon are comments, such as the heartbeat.
			return event.startsWith(":") ? stream.next() : event;
		}).get(10, TimeUnit.SECONDS);
	}

	/** Stands in for the Google login: puts a signed-in user into the session. */
	@TestConfiguration(proxyBeanMethods = false)
	static class TestLogin {

		@Bean
		FilterRegistrationBean<Filter> testLoginFilter() {
			FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>((request, response, chain) -> {
				HttpServletRequest http = (HttpServletRequest) request;
				if (http.getHeader(LOGIN_HEADER) != null) {
					http.getSession()
						.setAttribute("SPRING_SECURITY_CONTEXT",
								new SecurityContextImpl(new TestingAuthenticationToken("user", null, "USER")));
				}
				chain.doFilter(request, response);
			});
			registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
			return registration;
		}

	}

}
