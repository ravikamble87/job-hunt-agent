package com.jobhuntagent.app.run;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import com.jobhuntagent.domain.Phase;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUser
@WebMvcTest(RunController.class)
class RunControllerTest {

	private static final LocalDate RUN_DATE = LocalDate.of(2026, 12, 18);

	private static final Instant STARTED = Instant.parse("2026-12-18T03:15:00Z");

	private final MockMvc mockMvc;

	@MockitoBean
	private DailyRunOrchestrator orchestrator;

	@MockitoBean
	private RunQueries queries;

	@MockitoBean
	private AgentRuns agentRuns;

	@MockitoBean
	private ChangeStreams streams;

	@Autowired
	RunControllerTest(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void startedRunReturns201AndParamsDefaultToManualFull() throws Exception {
		given(orchestrator.trigger(TriggerType.MANUAL))
			.willReturn(new RunTriggerResult(7L, RUN_DATE, RunStatus.RUNNING, false));

		mockMvc.perform(post("/api/runs/trigger").with(csrf()))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.runId").value(7))
			.andExpect(jsonPath("$.runDate").value("2026-12-18"))
			.andExpect(jsonPath("$.status").value("RUNNING"));
	}

	@Test
	void resumedRunReturns200() throws Exception {
		given(orchestrator.trigger(TriggerType.MANUAL))
			.willReturn(new RunTriggerResult(7L, RUN_DATE, RunStatus.RUNNING, true));

		mockMvc.perform(post("/api/runs/trigger").with(csrf()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RUNNING"))
			.andExpect(jsonPath("$.resumed").value(true));
	}

	@Test
	void skippedRunReturns200AndParamsArePassedOn() throws Exception {
		given(orchestrator.trigger(TriggerType.LOGON))
			.willReturn(new RunTriggerResult(7L, RUN_DATE, RunStatus.SKIPPED_ALREADY_RAN, false));

		mockMvc.perform(post("/api/runs/trigger").with(csrf()).param("type", "LOGON"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.runId").value(7))
			.andExpect(jsonPath("$.status").value("SKIPPED_ALREADY_RAN"));
	}

	@Test
	void todayReturnsTheRunWithItsPhases() throws Exception {
		given(queries.findToday()).willReturn(Optional.of(new RunView(7, RUN_DATE, TriggerType.MANUAL, RunStatus.PARTIAL,
				STARTED, STARTED.plusSeconds(3600), STARTED.plusSeconds(5), "Job portals: Please sign in.",
				List.of(new RunView.PhaseView(Phase.PORTALS, RunStatus.PARTIAL, "Please sign in.", 1, STARTED,
						STARTED.plusSeconds(1800), STARTED.plusSeconds(5))),
				List.of())));

		mockMvc.perform(get("/api/runs/today"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(7))
			.andExpect(jsonPath("$.runDate").value("2026-12-18"))
			.andExpect(jsonPath("$.startedAt").value("2026-12-18T03:15:00Z"))
			.andExpect(jsonPath("$.phases[0].phase").value("PORTALS"))
			.andExpect(jsonPath("$.phases[0].message").value("Please sign in."));
	}

	@Test
	void todayReturns404WithoutARun() throws Exception {
		mockMvc.perform(get("/api/runs/today")).andExpect(status().isNotFound());
	}

	@Test
	void thePhasesAreExplained() throws Exception {
		mockMvc.perform(get("/api/phases"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(5))
			.andExpect(jsonPath("$[1].title").value("LinkedIn hiring posts"));
	}

	@Test
	void theRunCanBeStopped() throws Exception {
		mockMvc.perform(post("/api/runs/stop").with(csrf())).andExpect(status().isAccepted());

		verify(orchestrator).stopNow();
	}

	@Test
	void unknownTriggerTypeReturns400() throws Exception {
		mockMvc.perform(post("/api/runs/trigger").with(csrf()).param("type", "NOPE")).andExpect(status().isBadRequest());

		verifyNoInteractions(orchestrator);
	}

}
