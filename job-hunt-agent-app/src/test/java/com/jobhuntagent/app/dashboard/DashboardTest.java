package com.jobhuntagent.app.dashboard;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.settings.JobHuntSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUser
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class DashboardTest {

	private final MockMvc mockMvc;

	private final JdbcClient jdbcClient;

	private final JobHuntSettings settings;

	@Autowired
	DashboardTest(MockMvc mockMvc, JdbcClient jdbcClient, JobHuntSettings settings) {
		this.mockMvc = mockMvc;
		this.jdbcClient = jdbcClient;
		this.settings = settings;
	}

	@BeforeEach
	@AfterEach
	void clean() {
		jdbcClient.sql("TRUNCATE action, contact, job_posting, agent_run, daily_counter, verification, llm_cost_ledger CASCADE").update();
	}

	@Test
	void tellsWhatTheUserHasToKnow() throws Exception {
		jdbcClient.sql("""
				INSERT INTO agent_run (portal, agent, status, message, started_at, finished_at)
				VALUES ('alpha', 'PORTAL_SEARCH', 'STOPPED', 'Please sign in.', now(), now())
				""").update();
		mockMvc.perform(get("/api/status"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.banners[*].kind").value(contains("LOOK_AT_AGENT", "GMAIL")))
			.andExpect(jsonPath("$.banners[0].text").value("Alpha: Please sign in."))
			.andExpect(jsonPath("$.counts.toApprove").value(0))
			.andExpect(jsonPath("$.agents[0].portal").value("alpha"));

		jdbcClient.sql("""
				INSERT INTO llm_cost_ledger (agent, provider, model, task_type, outcome, input_tokens, output_tokens, cost_inr, created_at)
				VALUES ('JOB_SCORER', 'CLAUDE', 'm', 'SCORE', 'SUCCEEDED', 0, 0, 1000, now())
				""").update();
		mockMvc.perform(get("/api/status"))
			.andExpect(jsonPath("$.banners[*].kind").value(hasItem("COST_LIMIT")))
			.andExpect(jsonPath("$.limits[4].used").value(1));
	}

	@Test
	void showsWhatStandsBehindAJob() throws Exception {
		long job = jdbcClient.sql("""
				INSERT INTO job_posting (portal, external_id, url, title, company, fingerprint)
				VALUES ('alpha', '1', 'https://alpha.example.com/1', 'Lead', 'Globex', 'globex|lead|') RETURNING id
				""").query(Long.class).single();
		jdbcClient.sql("""
				INSERT INTO verification (subject, agent, verdict, problems, created_at)
				VALUES ('job:alpha:1', 'JOB_SCORER', 'FAILED', '["Too many points"]', now())
				""").update();
		jdbcClient.sql("""
				INSERT INTO llm_cost_ledger (agent, subject, provider, model, task_type, outcome, prompt, reply, input_tokens, output_tokens, cost_inr, created_at)
				VALUES ('JOB_SCORER', 'job:alpha:1', 'OLLAMA', 'm', 'SCORE', 'SUCCEEDED', 'Why?', 'So.', 0, 0, 0, now())
				""").update();

		mockMvc.perform(get("/api/checks").param("job", String.valueOf(job)))
			.andExpect(jsonPath("$.verdicts[0].problems[0]").value("Too many points"))
			.andExpect(jsonPath("$.calls[0].model").value("ollama:m"))
			.andExpect(jsonPath("$.calls[0].reply").value("So."));
		mockMvc.perform(get("/api/checks").param("job", "0")).andExpect(status().isNotFound());
	}

	@Test
	void theSettingsShowDefaultsAndNoSecrets() throws Exception {
		String body = mockMvc.perform(get("/api/settings"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.settings[?(@.section == 'apply' && @.name == 'mode')].isDefault").value(true))
			.andExpect(jsonPath("$.settings[?(@.section == 'general' && @.name == 'applicationEmail')].isDefault").value(false))
			.andExpect(jsonPath("$.settings[?(@.section == 'models' && @.name == 'gemini.apiKey')].value").value("not set"))
			.andReturn()
			.getResponse()
			.getContentAsString();

		assertThat(body).doesNotContain(settings.login().googleClientSecret(), settings.login().runTriggerToken(),
				settings.database().password());
	}

	@Test
	void onlyKnownServicesCanBeAllowed() throws Exception {
		mockMvc.perform(put("/api/settings/paid-services/OTHER").with(csrf())).andExpect(status().isNotFound());
	}

}
