package com.jobhuntagent.app.run;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import com.jobhuntagent.domain.RunMode;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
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
@WebMvcTest(RunController.class)
class RunControllerTest {

	private static final LocalDate RUN_DATE = LocalDate.of(2026, 12, 18);

	private static final Instant STARTED = Instant.parse("2026-12-18T03:15:00Z");

	private final MockMvc mockMvc;

	@MockitoBean
	private DailyRunOrchestrator orchestrator;

	@MockitoBean
	private RunQueries queries;

	@Autowired
	RunControllerTest(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void startedRunReturns201AndParamsDefaultToManualFull() throws Exception {
		given(orchestrator.trigger(TriggerType.MANUAL, RunMode.FULL))
			.willReturn(new RunTriggerResult(7L, RUN_DATE, RunStatus.RUNNING, false));

		mockMvc.perform(post("/api/runs/trigger").with(csrf()))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.runId").value(7))
			.andExpect(jsonPath("$.runDate").value("2026-12-18"))
			.andExpect(jsonPath("$.status").value("RUNNING"));
	}

	@Test
	void resumedRunReturns200() throws Exception {
		given(orchestrator.trigger(TriggerType.MANUAL, RunMode.FULL))
			.willReturn(new RunTriggerResult(7L, RUN_DATE, RunStatus.RUNNING, true));

		mockMvc.perform(post("/api/runs/trigger").with(csrf()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RUNNING"))
			.andExpect(jsonPath("$.resumed").value(true));
	}

	@Test
	void skippedRunReturns200AndParamsArePassedOn() throws Exception {
		given(orchestrator.trigger(TriggerType.LOGON, RunMode.ACTIVE_ONLY))
			.willReturn(new RunTriggerResult(7L, RUN_DATE, RunStatus.SKIPPED_ALREADY_RAN, false));

		mockMvc.perform(post("/api/runs/trigger").with(csrf()).param("type", "LOGON").param("mode", "ACTIVE_ONLY"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.runId").value(7))
			.andExpect(jsonPath("$.status").value("SKIPPED_ALREADY_RAN"));
	}

	@Test
	void todayReturnsTheRun() throws Exception {
		given(queries.findToday()).willReturn(Optional.of(new RunView(7, RUN_DATE, RunMode.FULL, TriggerType.MANUAL,
				RunStatus.FAILED, STARTED, STARTED.plusSeconds(1800), STARTED.plusSeconds(5), "Step 1 failed")));

		mockMvc.perform(get("/api/runs/today"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(7))
			.andExpect(jsonPath("$.runDate").value("2026-12-18"))
			.andExpect(jsonPath("$.startedAt").value("2026-12-18T03:15:00Z"))
			.andExpect(jsonPath("$.errorMessage").value("Step 1 failed"));
	}

	@Test
	void todayReturns404WithoutARun() throws Exception {
		mockMvc.perform(get("/api/runs/today")).andExpect(status().isNotFound());
	}

	@Test
	void stepsAreReturnedWithTheirJson() throws Exception {
		ObjectNode output = JsonMapper.shared().createObjectNode().put("found", 3);
		given(queries.findSteps(7)).willReturn(Optional.of(List.of(new StepView(1, "Connections", RunStatus.SUCCEEDED,
				2, null, output, null, BigDecimal.ZERO, STARTED, STARTED.plusSeconds(5)))));

		mockMvc.perform(get("/api/runs/7/steps"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].stepNo").value(1))
			.andExpect(jsonPath("$[0].attempt").value(2))
			.andExpect(jsonPath("$[0].output.found").value(3));
	}

	@Test
	void stepsOfAnUnknownRunReturn404() throws Exception {
		mockMvc.perform(get("/api/runs/99/steps")).andExpect(status().isNotFound());
	}

	@Test
	void unknownTriggerTypeReturns400() throws Exception {
		mockMvc.perform(post("/api/runs/trigger").with(csrf()).param("type", "NOPE")).andExpect(status().isBadRequest());

		verifyNoInteractions(orchestrator);
	}

}
