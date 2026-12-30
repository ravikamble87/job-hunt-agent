package com.jobhuntagent.app.profile;

import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.SettingsConfig;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUser
@WebMvcTest(ProfileController.class)
@Import({ ProfileConfig.class, ProfileLoader.class, SettingsConfig.class })
@EnableConfigurationProperties(JobHuntSettings.class)
class ProfileControllerTest {

	private final MockMvc mockMvc;

	@Autowired
	ProfileControllerTest(MockMvc mockMvc) {
		this.mockMvc = mockMvc;
	}

	@Test
	void returnsTheLoadedProfile() throws Exception {
		mockMvc.perform(get("/api/profile"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Alex Example"))
			.andExpect(jsonPath("$.approvedTitles[0]").value("Technical Lead"))
			.andExpect(jsonPath("$.employers[0].positions[0].start").value("2021-04"))
			.andExpect(jsonPath("$.proofPoints[0].employer").value("example-bank"))
			.andExpect(jsonPath("$.skills[1].synonyms[0]").value("Apache Kafka"));
	}

}
