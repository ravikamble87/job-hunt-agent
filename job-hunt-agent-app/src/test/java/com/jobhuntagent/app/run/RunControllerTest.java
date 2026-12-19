package com.jobhuntagent.app.run;

import java.time.LocalDate;

import com.jobhuntagent.domain.RunMode;
import com.jobhuntagent.domain.RunStatus;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RunController.class)
class RunControllerTest {

	private static final LocalDate RUN_DATE = LocalDate.of(2026, 12, 18);

	private final MockMvc mockMvc;

	@MockitoBean
	private DailyRunOrchestrator orchestrator;

	@Autowired
	RunControllerTest(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void startedRunReturns201AndParamsDefaultToManualFull() throws Exception {
		given(orchestrator.trigger(TriggerType.MANUAL, RunMode.FULL))
			.willReturn(new RunTriggerResult(7L, RUN_DATE, RunStatus.RUNNING, false));

		mockMvc.perform(post("/api/runs/trigger"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.runId").value(7))
			.andExpect(jsonPath("$.runDate").value("2026-12-18"))
			.andExpect(jsonPath("$.status").value("RUNNING"));
	}

	@Test
	void resumedRunReturns200() throws Exception {
		given(orchestrator.trigger(TriggerType.MANUAL, RunMode.FULL))
			.willReturn(new RunTriggerResult(7L, RUN_DATE, RunStatus.RUNNING, true));

		mockMvc.perform(post("/api/runs/trigger"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("RUNNING"))
			.andExpect(jsonPath("$.resumed").value(true));
	}

	@Test
	void skippedRunReturns200AndParamsArePassedOn() throws Exception {
		given(orchestrator.trigger(TriggerType.LOGON, RunMode.ACTIVE_ONLY))
			.willReturn(new RunTriggerResult(7L, RUN_DATE, RunStatus.SKIPPED_ALREADY_RAN, false));

		mockMvc.perform(post("/api/runs/trigger").param("type", "LOGON").param("mode", "ACTIVE_ONLY"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.runId").value(7))
			.andExpect(jsonPath("$.status").value("SKIPPED_ALREADY_RAN"));
	}

	@Test
	void unknownTriggerTypeReturns400() throws Exception {
		mockMvc.perform(post("/api/runs/trigger").param("type", "NOPE")).andExpect(status().isBadRequest());

		verifyNoInteractions(orchestrator);
	}

}
