package com.jobhuntagent.app.dashboard;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** What stands behind a row of the dashboard: the verdicts about it, and what the models were asked. */
@RestController
@RequestMapping("/api/checks")
class CheckController {

	record Verdict(String agent, String verdict, List<String> problems, String madeBy, String checkedBy, Instant at) {
	}

	record ModelCall(String agent, String task, String model, String outcome, String prompt, String reply, BigDecimal costInr,
			Long durationMs, Instant at) {
	}

	record Checks(List<Verdict> verdicts, List<ModelCall> calls) {
	}

	private final JdbcClient jdbcClient;

	private final JsonMapper jsonMapper;

	CheckController(JdbcClient jdbcClient, JsonMapper jsonMapper) {
		this.jdbcClient = jdbcClient;
		this.jsonMapper = jsonMapper;
	}

	/**
	 * Either {@code job}, the id of a job, or {@code subject}, the name under which an agent did
	 * its work, such as "action:12". The latest come first.
	 */
	@GetMapping
	Checks checks(@RequestParam(required = false) Long job, @RequestParam(required = false) String subject) {
		String name = (job == null) ? subject : jdbcClient.sql("SELECT 'job:' || portal || ':' || external_id FROM job_posting WHERE id = :id")
			.param("id", job)
			.query(String.class)
			.optional()
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
		return new Checks(jdbcClient.sql("""
				SELECT agent, verdict, problems, producer_model, verifier_model, created_at FROM verification
				WHERE subject = :subject ORDER BY id DESC LIMIT 20
				""")
			.param("subject", name)
			.query((rs, rowNum) -> new Verdict(rs.getString("agent"), rs.getString("verdict"),
					jsonMapper.readValue(rs.getString("problems"), new TypeReference<List<String>>() {
					}), rs.getString("producer_model"), rs.getString("verifier_model"), rs.getTimestamp("created_at").toInstant()))
			.list(), jdbcClient.sql("""
				SELECT agent, task_type AS task, lower(provider) || ':' || model AS model, outcome, prompt, reply, cost_inr,
				    duration_ms, created_at AS at
				FROM llm_cost_ledger WHERE subject = :subject ORDER BY id DESC LIMIT 20
				""").param("subject", name).query(ModelCall.class).list());
	}

}
