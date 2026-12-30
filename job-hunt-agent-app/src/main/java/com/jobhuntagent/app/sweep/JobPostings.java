package com.jobhuntagent.app.sweep;

import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import com.jobhuntagent.domain.JobDecision;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The jobs found on the portals. */
@Repository
class JobPostings {

	/** {@code isNew} is false if an earlier search had already found the posting; {@code read} if its page was read. */
	record Saved(long id, boolean isNew, boolean read) {
	}

	private final JdbcClient jdbcClient;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	JobPostings(JdbcClient jdbcClient, JsonMapper jsonMapper, Clock clock) {
		this.jsonMapper = jsonMapper;
		this.jdbcClient = jdbcClient;
		this.clock = clock;
	}

	/** Stores a posting from a list of results. What was read from its own page is kept. */
	Saved save(FoundJob job) {
		return jdbcClient.sql("""
				INSERT INTO job_posting AS p (portal, external_id, url, title, company, location, experience,
				    description, poster_type, apply_method, fingerprint, first_seen_at, last_seen_at)
				VALUES (:portal, :externalId, :url, :title, :company, :location, :experience, :description,
				    :posterType, :applyMethod, :fingerprint, :now, :now)
				ON CONFLICT (portal, external_id) DO UPDATE
				SET url = EXCLUDED.url, title = EXCLUDED.title, company = EXCLUDED.company,
				    location = EXCLUDED.location, experience = EXCLUDED.experience,
				    description = COALESCE(EXCLUDED.description, p.description),
				    poster_type = EXCLUDED.poster_type, apply_method = COALESCE(EXCLUDED.apply_method, p.apply_method),
				    fingerprint = EXCLUDED.fingerprint, last_seen_at = EXCLUDED.last_seen_at
				RETURNING id, xmax = 0 AS is_new, details_read_at IS NOT NULL AS read
				""") // xmax is 0 only for a row that was inserted and not updated.
			.param("portal", job.portal())
			.param("externalId", job.externalId())
			.param("url", job.url())
			.param("title", shorten(job.title(), 300))
			.param("company", shorten(job.company(), 200))
			.param("location", shorten(job.location(), 300))
			.param("experience", shorten(job.experience(), 100))
			.param("description", job.description())
			.param("posterType", job.posterType().name())
			.param("applyMethod", (job.applyMethod() != null) ? job.applyMethod().name() : null)
			.param("fingerprint", job.fingerprint().value())
			.param("now", clock.instant().atOffset(ZoneOffset.UTC))
			.query((rs, rowNum) -> new Saved(rs.getLong("id"), rs.getBoolean("is_new"), rs.getBoolean("read")))
			.single();
	}

	void saveDetails(long id, JobDetails details) {
		jdbcClient.sql("""
				UPDATE job_posting
				SET description = :description, apply_here = :applyHere, apply_method = :applyMethod, details_read_at = :now
				WHERE id = :id
				""")
			.param("id", id)
			.param("description", details.description())
			.param("applyHere", details.applyHere(), Types.BOOLEAN)
			.param("applyMethod", (details.applyMethod() != null) ? details.applyMethod().name() : null)
			.param("now", clock.instant().atOffset(ZoneOffset.UTC))
			.update();
	}

	/** Seen on a portal since {@code since}, best first. */
	List<JobView> findSeenSince(Instant since) {
		return jdbcClient.sql("""
				SELECT p.id, p.portal, p.url, p.title, p.company, p.location, p.experience, p.poster_type, p.apply_here,
				    p.details_read_at IS NOT NULL AS read, p.score, p.score_reasons, p.scored_by, c.portal AS claimed_on,
				    p.decision
				FROM job_posting p LEFT JOIN application_claim c ON c.fingerprint = p.fingerprint
				WHERE p.last_seen_at >= :since ORDER BY p.score DESC NULLS LAST, read DESC, p.id DESC LIMIT 500
				""")
			.param("since", since.atOffset(ZoneOffset.UTC))
			.query((rs, rowNum) -> new JobView(rs.getLong("id"), rs.getString("portal"), rs.getString("url"),
					rs.getString("title"), rs.getString("company"), rs.getString("location"), rs.getString("experience"),
					rs.getString("poster_type"), (Boolean) rs.getObject("apply_here"), rs.getBoolean("read"),
					rs.getObject("score", Integer.class), reasons(rs.getString("score_reasons")),
					rs.getString("scored_by"), rs.getString("claimed_on"),
					(rs.getString("decision") != null) ? JobDecision.valueOf(rs.getString("decision")) : null))
			.list();
	}

	/** Null takes the decision back. Returns false if there is no such job. */
	boolean decide(long id, JobDecision decision) {
		return jdbcClient.sql("UPDATE job_posting SET decision = :decision WHERE id = :id")
			.param("id", id)
			.param("decision", (decision != null) ? decision.name() : null)
			.update() == 1;
	}

	private List<String> reasons(String json) {
		return (json != null) ? List.of(jsonMapper.readValue(json, String[].class)) : List.of();
	}

	private static String shorten(String text, int length) {
		return (text != null && text.length() > length) ? text.substring(0, length) : text;
	}

	void saveScore(long id, JobScore score) {
		jdbcClient.sql("""
				UPDATE job_posting
				SET score = :score, score_reasons = CAST(:reasons AS jsonb), scored_by = :scoredBy WHERE id = :id
				""")
			.param("id", id)
			.param("score", score.points())
			.param("reasons", jsonMapper.writeValueAsString(score.reasons()))
			.param("scoredBy", score.scoredBy().name())
			.update();
	}

}
