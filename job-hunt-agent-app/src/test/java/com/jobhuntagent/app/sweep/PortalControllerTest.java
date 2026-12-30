package com.jobhuntagent.app.sweep;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import com.jobhuntagent.app.sweep.PortalRuns.PortalRun;
import com.jobhuntagent.domain.PortalRunStatus;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.BDDMockito.given;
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
	private PortalRuns runs;

	@MockitoBean
	private JobPostings postings;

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
				new PortalRun(3, "alpha", PortalRunStatus.STOPPED, "Please sign in.", 5, 4, 0, MIDNIGHT, MIDNIGHT)));
		given(postings.findSeenSince(MIDNIGHT)).willReturn(List.of(new JobView(1, "alpha", "https://example.com/1", "Java Lead",
				"Globex", "Pune", null, "UNKNOWN", null, false, 7, List.of("+3 level: Lead"), "RULES", null)));

		mockMvc.perform(get("/api/portals/today"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.runs[0].status").value("STOPPED"))
			.andExpect(jsonPath("$.jobs[0].score").value(7));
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
