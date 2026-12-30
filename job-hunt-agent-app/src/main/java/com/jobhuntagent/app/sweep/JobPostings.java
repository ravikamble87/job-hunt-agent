package com.jobhuntagent.app.sweep;

import java.time.Clock;
import java.time.ZoneOffset;

import tools.jackson.databind.json.JsonMapper;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The jobs found on the portals. */
@Repository
class JobPostings {

	/** {@code isNew} is false if an earlier search had already found the posting. */
	record Saved(long id, boolean isNew) {
	}

	private final JdbcClient jdbcClient;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	JobPostings(JdbcClient jdbcClient, JsonMapper jsonMapper, Clock clock) {
		this.jsonMapper = jsonMapper;
		this.jdbcClient = jdbcClient;
		this.clock = clock;
	}

	/** Stores a new posting or updates a known one. A missing description keeps the stored one. */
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
				    poster_type = EXCLUDED.poster_type, apply_method = EXCLUDED.apply_method,
				    fingerprint = EXCLUDED.fingerprint, last_seen_at = EXCLUDED.last_seen_at
				RETURNING id, xmax = 0 AS is_new
				""") // xmax is 0 only for a row that was inserted and not updated.
			.param("portal", job.portal())
			.param("externalId", job.externalId())
			.param("url", job.url())
			.param("title", job.title())
			.param("company", job.company())
			.param("location", job.location())
			.param("experience", job.experience())
			.param("description", job.description())
			.param("posterType", job.posterType().name())
			.param("applyMethod", (job.applyMethod() != null) ? job.applyMethod().name() : null)
			.param("fingerprint", job.fingerprint().value())
			.param("now", clock.instant().atOffset(ZoneOffset.UTC))
			.query((rs, rowNum) -> new Saved(rs.getLong("id"), rs.getBoolean("is_new")))
			.single();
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
