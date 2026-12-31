package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentRuns.AgentRun;
import com.jobhuntagent.app.run.AgentRuns;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.domain.ApplyMethod;
import com.jobhuntagent.domain.JobDecision;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.AgentRunStatus;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUser
@WebMvcTest(PortalController.class)
class PortalControllerTest {

	/** Midnight in India, on the 19th. */
	private static final Instant MIDNIGHT = Instant.parse("2026-12-18T18:30:00Z");

	private final MockMvc mockMvc;

	@MockitoBean
	private PortalSearch search;

	@MockitoBean
	private PortalApply apply;

	@MockitoBean
	private ApplicationClaims claims;

	@MockitoBean
	private AgentRuns runs;

	@MockitoBean
	private TrackerCopy trackerCopy;

	@MockitoBean
	private JobPostings postings;

	@MockitoBean
	private ApplyActions actions;

	@MockitoBean(answers = Answers.RETURNS_DEEP_STUBS)
	private JobHuntSettings settings;

	@Autowired
	PortalControllerTest(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void startsASearch() throws Exception {
		given(search.start()).willReturn(List.of("alpha"));

		mockMvc.perform(post("/api/portals/search").with(csrf()))
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$[0]").value("alpha"));
	}

	@Test
	void anotherWebsiteCannotStartASearch() throws Exception {
		mockMvc.perform(post("/api/portals/search")).andExpect(status().isForbidden());

		verifyNoInteractions(search);
	}

	@Test
	void todayStartsAtMidnightInIndia() throws Exception {
		given(runs.findLatest(MIDNIGHT)).willReturn(List.of(
				new AgentRun(3, null, "alpha", AgentType.PORTAL_SEARCH, AgentRunStatus.STOPPED, "Please sign in.", 5, 4, 0, 0, null, null, MIDNIGHT, MIDNIGHT)));
		given(postings.findSeenSince(MIDNIGHT)).willReturn(List.of(new JobView(1, "alpha", "https://example.com/1", "Java Lead",
				"Globex", "Pune", null, "UNKNOWN", null, false, 7, List.of("+3 level: Lead"), "RULES", null, null, null, null)));

		mockMvc.perform(get("/api/portals/today"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.runs[0].status").value("STOPPED"))
			.andExpect(jsonPath("$.jobs[0].score").value(7));
	}

	@Test
	void earlierDaysAndTheTimeLeft() throws Exception {
		given(search.searchable()).willReturn(List.of(new PortalSettings("alpha", "https://alpha.example.com", true,
				List.of(ApplyMethod.QUICK), List.of("java"), 10, 30, 80, 15, null, "a[href*='/job']", null, null)));
		given(runs.findLatest(MIDNIGHT)).willReturn(List.of(new AgentRun(3, null, "alpha", AgentType.PORTAL_SEARCH, AgentRunStatus.RUNNING, null, 30, 30,
				4, 10, "Reading.", null, MIDNIGHT, null)));

		mockMvc.perform(get("/api/portals/today?days=7"))
			.andExpect(status().isOk())
			// Six pages of one minute each.
			.andExpect(jsonPath("$.minutesLeft").value(6));

		verify(postings).findSeenSince(MIDNIGHT.minus(Duration.ofDays(6)));
	}

	@Test
	void remembersWhatTheUserDecided() throws Exception {
		given(actions.decide(5, JobDecision.CHOSEN)).willReturn(true);
		given(actions.decide(5, null)).willReturn(true);

		mockMvc.perform(post("/api/portals/jobs/5/decision?decision=CHOSEN").with(csrf())).andExpect(status().isNoContent());
		mockMvc.perform(post("/api/portals/jobs/5/decision").with(csrf())).andExpect(status().isNoContent());
		mockMvc.perform(post("/api/portals/jobs/6/decision?decision=CHOSEN").with(csrf())).andExpect(status().isNotFound());
		mockMvc.perform(post("/api/portals/jobs/5/decision?decision=MAYBE").with(csrf())).andExpect(status().isBadRequest());
	}

	@Test
	void stopsTheSearch() throws Exception {
		mockMvc.perform(post("/api/portals/stop").with(csrf())).andExpect(status().isAccepted());

		verify(search).stopAll(any());
		verify(apply).stopAll();
	}

	@Test
	void appliesOnlyWithTheTokenOfThePage() throws Exception {
		mockMvc.perform(post("/api/portals/apply")).andExpect(status().isForbidden());
		verifyNoInteractions(apply);

		given(apply.start()).willReturn(List.of("alpha"));
		mockMvc.perform(post("/api/portals/apply").with(csrf()))
			.andExpect(status().isAccepted())
			.andExpect(jsonPath("$[0]").value("alpha"));
	}

	@Test
	void theUserCanSayWhatHappened() throws Exception {
		JobFingerprint fingerprint = JobFingerprint.of("Globex", "Lead", "Pune");
		given(postings.findOrigin(5)).willReturn(Optional.of(new JobPostings.Origin("alpha", fingerprint)));

		mockMvc.perform(post("/api/portals/jobs/5/applied?sent=true").with(csrf())).andExpect(status().isNoContent());
		mockMvc.perform(post("/api/portals/jobs/6/applied?sent=true").with(csrf())).andExpect(status().isNotFound());

		verify(claims).settle(5, "alpha", fingerprint, true);
	}

	@Test
	void writesTheTrackerCopyOrSaysWhyNot() throws Exception {
		given(trackerCopy.write()).willReturn(Path.of("copy.xlsx"))
			.willThrow(new TrackerCopy.NotWrittenException("Close it.", null));

		mockMvc.perform(post("/api/portals/tracker-copy").with(csrf()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.file").value("copy.xlsx"));
		mockMvc.perform(post("/api/portals/tracker-copy").with(csrf()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("Close it."));
	}

	@TestConfiguration
	static class FixedClock {

		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(MIDNIGHT.plusSeconds(3600), ZoneOffset.UTC);
		}

	}

}
