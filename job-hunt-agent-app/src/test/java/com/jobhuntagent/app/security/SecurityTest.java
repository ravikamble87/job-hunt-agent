package com.jobhuntagent.app.security;

import java.time.LocalDate;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.run.RunTrigger;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.RunTriggerResult;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The whole application with its real filter chains; no request goes to Google. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SecurityTest {

	private static final String TOKEN = "test-token-test-token-test-token";

	private final MockMvc mockMvc;

	// Reports every run as skipped, so that no steps are executed.
	@MockitoBean
	private RunTrigger runTrigger;

	@Autowired
	SecurityTest(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@BeforeEach
	void skipRuns() {
		given(runTrigger.trigger(any())).willReturn(
				new RunTriggerResult(7L, LocalDate.of(2026, 12, 18), RunStatus.SKIPPED_ALREADY_RAN, false));
	}

	@ParameterizedTest
	@ValueSource(strings = { "/api/companies", "/api/companies/1", "/api/profile", "/api/runs/today",
			"/api/runs/1", "/api/runs", "/api/agent-runs/1/events", "/api/changes", "/api/phases", "/actuator/info", "/actuator", "/index.html", "/unknown",
			"/api/portals/today", "/api/status", "/api/settings", "/api/checks", "/api/actions", "/api/contacts",
			"/api/linkedin/posts", "/api/gmail/connect", "/api/gmail/callback" })
	void readingWithoutLoginReturns401(String path) throws Exception {
		mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
	}

	@ParameterizedTest
	@ValueSource(strings = { "/api/runs/trigger", "/api/import/tracker", "/api/portals/stop",
			"/api/portals/jobs/1/decision", "/api/actions/approve-all", "/api/actions/send", "/api/export",
			"/api/gmail/disconnect" })
	void writingWithoutLoginReturns401(String path) throws Exception {
		mockMvc.perform(post(path).with(csrf())).andExpect(status().isUnauthorized());

		verifyNoInteractions(runTrigger);
	}

	@Test
	void startPageLeadsToGoogle() throws Exception {
		mockMvc.perform(get("/"))
			.andExpect(status().isFound())
			.andExpect(redirectedUrl("/oauth2/authorization/google"));
		mockMvc.perform(get("/oauth2/authorization/google"))
			.andExpect(status().isFound())
			.andExpect(header().string("Location", startsWith("https://accounts.google.com/")));
	}

	@ParameterizedTest
	@ValueSource(strings = { "/jobs.html", "/posts.html", "/companies.html", "/actions.html", "/runs.html", "/settings.html", "/help.html" })
	void viewerLeadsToGoogleAndBack(String page) throws Exception {
		HttpSession session = mockMvc.perform(get(page))
			.andExpect(status().isFound())
			.andExpect(redirectedUrl("/oauth2/authorization/google"))
			.andReturn()
			.getRequest()
			.getSession(false);

		assertThat(session).isNotNull();
		// Where the login success handler goes next.
		assertThat(session.getAttribute("SPRING_SECURITY_SAVED_REQUEST")).isInstanceOfSatisfying(SavedRequest.class,
				saved -> assertThat(saved.getRedirectUrl()).isEqualTo("http://localhost" + page));
	}

	@Test
	void signedInUserCanRead() throws Exception {
		mockMvc.perform(get("/api/profile").with(oidcLogin())).andExpect(status().isOk());
	}

	@Test
	void signedInUserNeedsACsrfTokenToWrite() throws Exception {
		mockMvc.perform(post("/api/runs/trigger").with(oidcLogin())).andExpect(status().isForbidden());
		verifyNoInteractions(runTrigger);

		mockMvc.perform(post("/api/runs/trigger").with(oidcLogin()).with(csrf())).andExpect(status().isOk());
	}

	@Test
	void tokenStartsARunWithoutCreatingASession() throws Exception {
		mockMvc.perform(post("/api/runs/trigger").header(TriggerTokenFilter.HEADER, TOKEN))
			.andExpect(status().isOk())
			.andExpect(request().sessionAttributeDoesNotExist("SPRING_SECURITY_CONTEXT"))
			.andExpect(cookie().doesNotExist("JSESSIONID"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "wrong", TOKEN + "x" })
	void wrongTokenReturns401(String token) throws Exception {
		mockMvc.perform(post("/api/runs/trigger").header(TriggerTokenFilter.HEADER, token))
			.andExpect(status().isUnauthorized());

		verifyNoInteractions(runTrigger);
	}

	@Test
	void tokenOpensNothingElse() throws Exception {
		for (String path : new String[] { "/api/companies", "/api/profile", "/api/runs/today", "/api/runs/trigger",
				"/api/agent-runs/1/events", "/api/changes" }) {
			mockMvc.perform(get(path).header(TriggerTokenFilter.HEADER, TOKEN)).andExpect(status().isUnauthorized());
		}
		mockMvc.perform(post("/api/import/tracker").header(TriggerTokenFilter.HEADER, TOKEN).with(csrf()))
			.andExpect(status().isUnauthorized());
	}

}
