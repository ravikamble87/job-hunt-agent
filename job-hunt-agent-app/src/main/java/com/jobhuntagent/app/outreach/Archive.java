package com.jobhuntagent.app.outreach;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import com.jobhuntagent.app.run.Changed;
import com.jobhuntagent.app.settings.OutreachSettings;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionOperations;

/** Puts away what is finished. Nothing is deleted, so the app still knows every job and every message. */
@Repository
class Archive {

	record Result(int actions, int jobs) {
	}

	private final JdbcClient jdbcClient;

	private final TransactionOperations transaction;

	private final OutreachSettings settings;

	private final Clock clock;

	private final ApplicationEventPublisher publisher;

	Archive(JdbcClient jdbcClient, TransactionOperations transaction, OutreachSettings settings, Clock clock,
			ApplicationEventPublisher publisher) {
		this.jdbcClient = jdbcClient;
		this.transaction = transaction;
		this.settings = settings;
		this.clock = clock;
		this.publisher = publisher;
	}

	Result tidy() {
		Instant now = clock.instant();
		int days = settings.closeAfterNoReplyDays();
		OffsetDateTime old = now.minus(Duration.ofDays(days)).atOffset(ZoneOffset.UTC);
		Result result = transaction.execute(status -> {
			int actions = jdbcClient.sql("""
					UPDATE action SET status = 'CLOSED', result = 'No reply after ' || :days || ' days.', updated_at = :now,
					    archived_at = :now
					WHERE archived_at IS NULL AND reply IS NULL AND sent_at < :old
					  AND (status = 'SENT' OR (status = 'DONE' AND type = 'APPLY'))
					""").param("days", String.valueOf(days)).param("now", now.atOffset(ZoneOffset.UTC)).param("old", old).update();
			actions += jdbcClient.sql("""
					UPDATE action SET archived_at = :now
					WHERE archived_at IS NULL AND (status = 'REJECTED' OR reply = 'NOT_INTERESTED' AND status = 'DONE'
					      OR status = 'FAILED' AND updated_at < :old)
					""").param("now", now.atOffset(ZoneOffset.UTC)).param("old", old).update();
			// The job goes with its application, wherever it was seen; and what no portal shows any more goes too.
			int jobs = jdbcClient.sql("""
					UPDATE job_posting p SET archived_at = :now
					WHERE p.archived_at IS NULL AND (
					    EXISTS (SELECT 1 FROM action a WHERE a.type = 'APPLY' AND a.fingerprint = p.fingerprint AND a.archived_at IS NOT NULL)
					    OR (p.last_seen_at < :old
					        AND NOT EXISTS (SELECT 1 FROM action a WHERE a.type = 'APPLY' AND a.fingerprint = p.fingerprint
					                        AND a.archived_at IS NULL)
					        AND NOT EXISTS (SELECT 1 FROM action_job aj JOIN action a ON a.id = aj.action_id
					                        WHERE aj.job_id = p.id AND a.archived_at IS NULL)))
					""").param("now", now.atOffset(ZoneOffset.UTC)).param("old", old).update();
			return new Result(actions, jobs);
		});
		publisher.publishEvent(Changed.NOW);
		return result;
	}

}
