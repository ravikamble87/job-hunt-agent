package com.jobhuntagent.app.sweep;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUser
@WebMvcTest(JobExportController.class)
@Import(JobFileWriter.class)
class JobExportControllerTest {

	private final MockMvc mockMvc;

	@MockitoBean
	private JobPostings postings;

	@Autowired
	JobExportControllerTest(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void theFileIsSafeToShareUnlessAskedOtherwise() throws Exception {
		given(postings.findForExport(Set.of(1L, 2L))).willReturn(List.of(new JobExportRow(9, "Java Lead", "Globex", "Pune", null,
				"alpha", "https://example.com/1", LocalDate.of(2026, 12, 18), null, null, null, null, null, List.of(), "secret")));

		mockMvc.perform(get("/api/portals/jobs/export?ids=1,2&format=CSV"))
			.andExpect(status().isOk())
			// Already the 19th in India.
			.andExpect(header().string("Content-Disposition", "attachment; filename=\"jobs-2026-12-19.csv\""))
			.andExpect(content().string(containsString("Globex")))
			.andExpect(content().string(not(containsString("secret"))));
		mockMvc.perform(get("/api/portals/jobs/export?ids=1,2&format=CSV&safeToShare=false"))
			.andExpect(header().string("Content-Disposition", "attachment; filename=\"jobs-2026-12-19-private.csv\""))
			.andExpect(content().string(containsString("secret")));
	}

	@Test
	void aListAndAKnownFormatAreNeeded() throws Exception {
		mockMvc.perform(get("/api/portals/jobs/export?ids=&format=CSV")).andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/portals/jobs/export?ids=1&format=PDF")).andExpect(status().isBadRequest());
	}

	@TestConfiguration
	static class FixedClock {

		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(Instant.parse("2026-12-18T19:30:00Z"), ZoneOffset.UTC);
		}

	}

}
