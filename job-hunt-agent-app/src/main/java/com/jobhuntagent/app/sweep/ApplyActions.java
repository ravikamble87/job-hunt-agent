package com.jobhuntagent.app.sweep;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;

import com.jobhuntagent.app.run.Changed;
import com.jobhuntagent.domain.ActionStatus;
import com.jobhuntagent.domain.JobDecision;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionOperations;

/**
 * The applications that are proposed, approved or done. One per job, even if the job is on
 * several portals: the fingerprint is unique among them.
 */
@Repository
class ApplyActions {

	record JobToApply(long id, String url, String title, String company, JobFingerprint fingerprint) {
	}

	private static final int MOST_PROPOSED = 500;

	private final JdbcClient jdbcClient;

	private final TransactionOperations transaction;

	private final Clock clock;

	private final ApplicationEventPublisher publisher;

	ApplyActions(JdbcClient jdbcClient, TransactionOperations transaction, Clock clock, ApplicationEventPublisher publisher) {
		this.jdbcClient = jdbcClient;
		this.transaction = transaction;
		this.clock = clock;
		this.publisher = publisher;
	}

	/**
	 * Proposes every good job that was read and can be applied to on one of these portals. Of
	 * several postings of a job the most direct one is taken: the company, then its recruiter,
	 * then an agency. {@code status} is APPROVED only if the user allowed that in the settings.
	 * Returns how many are new.
	 */
	int propose(Collection<String> portals, int minScore, ActionStatus status, Long runId) {
		if (portals.isEmpty()) {
			return 0;
		}
		int added = transaction.execute(tx -> {
			int isNew = jdbcClient.sql("""
					WITH route AS (
					    SELECT DISTINCT ON (p.fingerprint) p.id, p.fingerprint FROM job_posting p
					    WHERE p.portal IN (:portals) AND p.score >= :minScore AND p.details_read_at IS NOT NULL
					      AND p.apply_here IS DISTINCT FROM false AND p.archived_at IS NULL
					      AND p.company <> :unknown
					      AND NOT EXISTS (SELECT 1 FROM application_claim c WHERE c.fingerprint = p.fingerprint)
					    ORDER BY p.fingerprint, array_position(ARRAY['COMPANY', 'RECRUITER', 'AGENCY', 'UNKNOWN'], p.poster_type::text),
					        p.score DESC, p.id
					    LIMIT :most
					), added AS (
					    INSERT INTO action (type, status, fingerprint, run_id, created_at, updated_at)
					    SELECT 'APPLY', :status, fingerprint, CAST(:runId AS bigint), :now, :now FROM route
					    ON CONFLICT (fingerprint) WHERE type = 'APPLY' DO NOTHING RETURNING id, fingerprint
					)
					INSERT INTO action_job (action_id, job_id, kind)
					SELECT added.id, route.id, 'APPLY' FROM added JOIN route USING (fingerprint)
					""")
				.param("portals", portals)
				.param("unknown", FoundJob.UNKNOWN_COMPANY)
				.param("minScore", minScore)
				.param("status", status.name())
				.param("runId", runId)
				.param("now", now())
				.param("most", MOST_PROPOSED)
				.update();
			useBetterRoutes(portals);
			return isNew;
		});
		if (added > 0) {
			publisher.publishEvent(Changed.NOW);
		}
		return added;
	}

	/**
	 * Closes what waits although the job was applied to, for example by the user on the website.
	 * An application that is not confirmed stays as it is, and so does a job the user rejected.
	 */
	void settleApplied() {
		int settled = jdbcClient.sql("""
				UPDATE action a SET status = 'DONE', updated_at = :now,
				    result = CASE WHEN c.applied_by = 'AGENT' THEN 'The website confirmed it.' ELSE 'You had already applied to it.' END,
				    sent_at = CAST(c.claimed_on AS timestamp) AT TIME ZONE 'Asia/Kolkata'
				FROM application_claim c
				WHERE a.type = 'APPLY' AND c.fingerprint = a.fingerprint AND c.status = 'APPLIED'
				  AND a.status IN ('PROPOSED', 'APPROVED', 'FAILED') AND a.archived_at IS NULL
				""").param("now", now()).update();
		if (settled > 0) {
			publisher.publishEvent(Changed.NOW);
		}
	}

	/** Another portal may show the same job later, posted by the company itself. Not once the user has decided. */
	private void useBetterRoutes(Collection<String> portals) {
		jdbcClient.sql("""
				UPDATE action_job aj SET job_id = better.id
				FROM action a, job_posting current, LATERAL (
				    SELECT p.id FROM job_posting p
				    WHERE p.fingerprint = a.fingerprint AND p.portal IN (:portals) AND p.details_read_at IS NOT NULL
				      AND p.apply_here IS DISTINCT FROM false
				      AND array_position(ARRAY['COMPANY', 'RECRUITER', 'AGENCY', 'UNKNOWN'], p.poster_type::text)
				        < array_position(ARRAY['COMPANY', 'RECRUITER', 'AGENCY', 'UNKNOWN'], current.poster_type::text)
				    ORDER BY array_position(ARRAY['COMPANY', 'RECRUITER', 'AGENCY', 'UNKNOWN'], p.poster_type::text), p.id LIMIT 1
				) better
				WHERE a.id = aj.action_id AND current.id = aj.job_id AND aj.kind = 'APPLY' AND a.status = 'PROPOSED'
				""").param("portals", portals).update();
	}

	/**
	 * What the user says about a job. Null takes an earlier decision back. Approving a job again
	 * that could not be applied to is a new try. Returns false if there is no such job.
	 */
	boolean decide(long jobId, JobDecision decision) {
		ActionStatus status = switch (decision) {
			case null -> ActionStatus.PROPOSED;
			case CHOSEN -> ActionStatus.APPROVED;
			case REJECTED -> ActionStatus.REJECTED;
		};
		boolean known = transaction.execute(tx -> {
			// A decision counts for the job, wherever it was seen. What was sent stays as it is.
			int rows = jdbcClient.sql("""
					INSERT INTO action AS a (type, status, fingerprint, created_at, updated_at)
					SELECT 'APPLY', :status, fingerprint, :now, :now FROM job_posting WHERE id = :job
					ON CONFLICT (fingerprint) WHERE type = 'APPLY' DO UPDATE
					SET status = CASE WHEN (a.status IN ('SENDING', 'DONE') OR a.sent_at IS NOT NULL) THEN a.status ELSE EXCLUDED.status END,
					    result = CASE WHEN (a.status IN ('SENDING', 'DONE') OR a.sent_at IS NOT NULL) THEN a.result END,
					    archived_at = CASE WHEN (a.status IN ('SENDING', 'DONE') OR a.sent_at IS NOT NULL) THEN a.archived_at END, updated_at = EXCLUDED.updated_at
					""").param("status", status.name()).param("job", jobId).param("now", now()).update();
			jdbcClient.sql("""
					INSERT INTO action_job (action_id, job_id, kind)
					SELECT a.id, p.id, 'APPLY' FROM job_posting p JOIN action a ON a.type = 'APPLY' AND a.fingerprint = p.fingerprint
					WHERE p.id = :job AND NOT EXISTS (SELECT 1 FROM action_job aj WHERE aj.action_id = a.id)
					ON CONFLICT DO NOTHING
					""").param("job", jobId).update();
			return rows == 1;
		});
		publisher.publishEvent(Changed.NOW);
		return known;
	}

	/** The approved jobs of a portal that nobody has applied to, best first. */
	List<JobToApply> approved(String portal, int minScore) {
		return jdbcClient.sql("""
				SELECT p.id, p.url, p.title, p.company, a.fingerprint
				FROM action a JOIN action_job aj ON aj.action_id = a.id JOIN job_posting p ON p.id = aj.job_id
				WHERE a.type = 'APPLY' AND a.status = 'APPROVED' AND p.portal = :portal AND p.score >= :minScore
				  AND p.apply_here IS DISTINCT FROM false
				  AND NOT EXISTS (SELECT 1 FROM application_claim c WHERE c.fingerprint = a.fingerprint)
				ORDER BY p.score DESC, p.id DESC
				""")
			.param("portal", portal)
			.param("minScore", minScore)
			.query((rs, rowNum) -> new JobToApply(rs.getLong("id"), rs.getString("url"), rs.getString("title"),
					rs.getString("company"), new JobFingerprint(rs.getString("fingerprint"))))
			.list();
	}

	/** {@code result} is a sentence for the user, or null. */
	void finish(JobFingerprint fingerprint, ActionStatus status, String result) {
		jdbcClient.sql("""
				UPDATE action SET status = :status, result = :result, updated_at = :now,
				    sent_at = CASE WHEN :status = 'DONE' THEN CAST(:now AS timestamptz) END
				WHERE type = 'APPLY' AND fingerprint = :fingerprint
				""")
			.param("status", status.name())
			.param("result", result)
			.param("now", now())
			.param("fingerprint", fingerprint.value())
			.update();
		publisher.publishEvent(Changed.NOW);
	}

	private OffsetDateTime now() {
		return clock.instant().atOffset(ZoneOffset.UTC);
	}

}
