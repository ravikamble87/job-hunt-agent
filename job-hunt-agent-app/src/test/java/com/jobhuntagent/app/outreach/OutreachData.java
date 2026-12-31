package com.jobhuntagent.app.outreach;

import com.jobhuntagent.domain.ActionStatus;
import com.jobhuntagent.domain.ActionType;

import org.springframework.jdbc.core.simple.JdbcClient;

/** Puts invented people, jobs and actions into the database of a test. */
class OutreachData {

	private final JdbcClient jdbcClient;

	private int number;

	OutreachData(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	void clean() {
		jdbcClient.sql("TRUNCATE action, contact, linkedin_post, job_posting, daily_counter, agent_run, application_claim CASCADE").update();
		jdbcClient.sql("DELETE FROM daily_run").update();
	}

	/** A message to a person of its own about a job of its own. */
	long message(ActionType type, ActionStatus status) {
		number++;
		long contact = jdbcClient.sql("""
				INSERT INTO contact (name, company, linkedin_url, email, source, verified, created_at, updated_at)
				VALUES ('Kim ' || :n, 'Globex', 'https://www.linkedin.com/in/kim-' || :n || '/', 'kim' || :n || '@example.com', 'MANUAL',
				    true, now(), now()) RETURNING id
				""").param("n", String.valueOf(number)).query(Long.class).single();
		return action(type, status, contact, "'2026-12-01T06:00:00Z'");
	}

	long action(ActionType type, ActionStatus status, Long contact, String sentAt) {
		number++;
		return jdbcClient.sql("""
				WITH job AS (
				    INSERT INTO job_posting (portal, external_id, url, title, company, fingerprint, score, score_reasons, scored_by, first_seen_at, last_seen_at)
				    VALUES ('alpha', :n, 'https://alpha.example.com/' || :n, 'Lead ' || :n, 'Globex', 'globex|lead|' || :n, 9, '[]', 'RULES', '2026-12-01T06:00:00Z', '2026-12-01T06:00:00Z')
				    RETURNING id
				), added AS (
				    INSERT INTO action (type, status, contact_id, draft_text, fingerprint, created_at, updated_at, sent_at)
				    VALUES (:type, :status, CAST(:contact AS bigint), 'Hello ' || :n, CASE WHEN :type = 'APPLY' THEN 'globex|lead|' || :n END,
				        '2026-12-01T06:00:00Z', '2026-12-01T06:00:00Z',
				        CASE WHEN :status IN ('SENT', 'DONE') THEN CAST(%s AS timestamptz) END)
				    RETURNING id
				)
				INSERT INTO action_job (action_id, job_id, kind)
				SELECT added.id, job.id, CASE WHEN :type = 'APPLY' THEN 'APPLY' ELSE 'OUTREACH' END FROM added, job RETURNING action_id
				""".formatted(sentAt))
			.param("n", String.valueOf(number))
			.param("type", type.name())
			.param("status", status.name())
			.param("contact", contact)
			.query(Long.class)
			.single();
	}

	/** Such as "SENT", or "FAILED: why". */
	String state(long action) {
		return jdbcClient.sql("SELECT status || COALESCE(': ' || result, '') FROM action WHERE id = :id")
			.param("id", action)
			.query(String.class)
			.single();
	}

	boolean archived(long action) {
		return jdbcClient.sql("SELECT archived_at IS NOT NULL FROM action WHERE id = :id")
			.param("id", action)
			.query(Boolean.class)
			.single();
	}

	void update(String sql) {
		jdbcClient.sql(sql).update();
	}

	int count(String sql) {
		return jdbcClient.sql(sql).query(Integer.class).single();
	}

}
