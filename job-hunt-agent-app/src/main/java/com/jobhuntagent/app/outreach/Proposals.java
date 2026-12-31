package com.jobhuntagent.app.outreach;

import java.sql.Types;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;

import com.jobhuntagent.app.run.Changed;
import com.jobhuntagent.app.sweep.FoundJob;
import com.jobhuntagent.domain.ActionType;
import com.jobhuntagent.domain.JobSource;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionOperations;

/** Messages that wait for the approval of the user. */
@Repository
class Proposals {

	private final JdbcClient jdbcClient;

	private final TransactionOperations transaction;

	private final Clock clock;

	private final ApplicationEventPublisher publisher;

	Proposals(JdbcClient jdbcClient, TransactionOperations transaction, Clock clock, ApplicationEventPublisher publisher) {
		this.jdbcClient = jdbcClient;
		this.transaction = transaction;
		this.clock = clock;
		this.publisher = publisher;
	}

	/**
	 * Good jobs, best first, about which nobody has been written to: not through this posting and
	 * not through the same job on another portal. Jobs the user is not interested in are left out.
	 * {@code source} null means all.
	 */
	List<OutreachJob> openJobs(int minScore, JobSource source) {
		return jdbcClient.sql("""
				SELECT DISTINCT ON (p.score, p.fingerprint) p.id, p.title, p.company, p.location, COALESCE(l.stack, '') AS stack,
				    p.score, l.contact_id AS author_id
				FROM job_posting p LEFT JOIN linkedin_post l ON l.job_id = p.id
				WHERE p.score >= :minScore AND p.archived_at IS NULL AND p.company <> :unknown
				  AND (CAST(:source AS varchar) IS NULL OR p.source = :source)
				  AND NOT EXISTS (SELECT 1 FROM action_job aj JOIN job_posting same ON same.id = aj.job_id
				                  WHERE aj.kind = 'OUTREACH' AND same.fingerprint = p.fingerprint)
				  AND NOT EXISTS (SELECT 1 FROM action a WHERE a.type = 'APPLY' AND a.fingerprint = p.fingerprint
				                  AND a.status = 'REJECTED')
				ORDER BY p.score DESC, p.fingerprint, l.contact_id NULLS LAST, p.id LIMIT 200
				""")
			.param("minScore", minScore)
			.param("unknown", FoundJob.UNKNOWN_COMPANY)
			.param("source", (source != null) ? source.name() : null, Types.VARCHAR)
			.query(OutreachJob.class)
			.list();
	}

	/** Returns false, and stores nothing, if somebody has been written to about one of the jobs meanwhile. */
	boolean add(ActionType type, long contactId, List<Long> jobIds, Draft draft, Long runId) {
		try {
			transaction.executeWithoutResult(status -> {
				long action = jdbcClient.sql("""
						INSERT INTO action (type, contact_id, run_id, subject, draft_text, warning, created_at, updated_at)
						VALUES (:type, :contact, :run, :subject, :text, :warning, :now, :now) RETURNING id
						""")
					.param("type", type.name())
					.param("contact", contactId)
					.param("run", runId, Types.BIGINT)
					.param("subject", draft.subject(), Types.VARCHAR)
					.param("text", draft.text().replace("\0", ""))
					.param("warning", draft.warning(), Types.VARCHAR)
					.param("now", clock.instant().atOffset(ZoneOffset.UTC))
					.query(Long.class)
					.single();
				for (long job : jobIds) {
					jdbcClient.sql("INSERT INTO action_job (action_id, job_id, kind) VALUES (:action, :job, 'OUTREACH')")
						.param("action", action)
						.param("job", job)
						.update();
				}
			});
		}
		catch (DuplicateKeyException ex) {
			return false;
		}
		publisher.publishEvent(Changed.NOW);
		return true;
	}

}
