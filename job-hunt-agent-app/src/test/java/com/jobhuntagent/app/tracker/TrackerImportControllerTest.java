package com.jobhuntagent.app.tracker;

import java.util.List;

import com.jobhuntagent.app.tracker.TrackerContent.SkippedRow;
import com.jobhuntagent.app.tracker.TrackerFileException.Reason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUser
@WebMvcTest(TrackerImportController.class)
class TrackerImportControllerTest {

	private final MockMvc mockMvc;

	@MockitoBean
	private TrackerImportService importService;

	@Autowired
	TrackerImportControllerTest(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void returnsTheReport() throws Exception {
		given(importService.importTracker(false)).willReturn(new ImportReport(false, 3, 1, 1, 0, 4,
				List.of(new SkippedRow("Company Heat Signals", 7, "no company name")), List.of(), List.of()));

		mockMvc.perform(post("/api/import/tracker").with(csrf()).param("dryRun", "false"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.dryRun").value(false))
			.andExpect(jsonPath("$.rowsRead").value(3))
			.andExpect(jsonPath("$.signalsAdded").value(4))
			.andExpect(jsonPath("$.skippedRows[0].row").value(7));
	}

	@Test
	void isADryRunUnlessAskedOtherwise() throws Exception {
		mockMvc.perform(post("/api/import/tracker").with(csrf())).andExpect(status().isOk());

		verify(importService).importTracker(true);
	}

	@ParameterizedTest
	@CsvSource({ "MISSING,404", "LOCKED,423", "INVALID,422" })
	void fileProblemsBecomeClearErrors(Reason reason, int expectedStatus) throws Exception {
		given(importService.importTracker(anyBoolean())).willThrow(new TrackerFileException(reason, "What went wrong"));

		mockMvc.perform(post("/api/import/tracker").with(csrf()))
			.andExpect(status().is(expectedStatus))
			.andExpect(jsonPath("$.detail").value("What went wrong"));
	}

}
