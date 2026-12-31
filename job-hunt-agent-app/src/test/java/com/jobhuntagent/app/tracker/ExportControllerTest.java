package com.jobhuntagent.app.tracker;

import java.nio.file.Path;

import com.jobhuntagent.app.tracker.Exporter.NotExportedException;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUser
@WebMvcTest(ExportController.class)
class ExportControllerTest {

	private final MockMvc mockMvc;

	@MockitoBean
	private Exporter exporter;

	@Autowired
	ExportControllerTest(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void writesTheFileOrSaysWhyNot() throws Exception {
		given(exporter.export()).willReturn(Path.of("export.xlsx")).willThrow(new NotExportedException("Close it.", null));

		mockMvc.perform(post("/api/export").with(csrf())).andExpect(status().isOk()).andExpect(jsonPath("$.file").value("export.xlsx"));
		mockMvc.perform(post("/api/export").with(csrf())).andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("Close it."));
	}

}
