package com.jobhuntagent.app.outreach;

import java.sql.Types;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.run.Changed;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.sweep.DailyCaps;
import com.jobhuntagent.domain.ActionType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Approved messages on their way out. Taking one uses a place of the daily limit in the same
 * transaction, so the limits also hold with several senders at once.
 */
@Repository
class Outbox {

	static final String NOT_SURE = "I am not sure whether it was sent. Please check. I will not send it again.";

	record Outgoing(long id, Contact contact, String subject, String text, LocalDate day) {
	}

	record Waiting(long id, long contactId, String conversationId) {
	}

	private static final Logger log = LoggerFactory.getLogger(Outbox.class);

	private final JdbcClient jdbcClient;

	private final TransactionOperations transaction;

	private final DailyCaps caps;

	private final JobHuntSettings settings;

	private final Clock clock;

	private final ApplicationEventPublisher publisher;

	Outbox(JdbcClient jdbcClient, TransactionOperations transaction, DailyCaps caps, JobHuntSettings settings, Clock clock,
			ApplicationEventPublisher publisher) {
		this.jdbcClient = jdbcClient;
		this.transaction = transaction;
		this.caps = caps;
		this.settings = settings;
		this.clock = clock;
		this.publisher = publisher;
	}

	/** Empty if nothing is approved or today's limit is reached. */
	Optional<Outgoing> take(ActionType type) {
		LocalDate today = BusinessTime.dateOf(clock.instant());
		Optional<Outgoing> taken = transaction.execute(status -> {
			if (!caps.tryUse(today, counter(type), cap(type))) {
				return Optional.empty();
			}
			Optional<Outgoing> next = jdbcClient.sql("""
					WITH next AS (
					    SELECT a.id FROM action a JOIN contact c ON c.id = a.contact_id
					    WHERE a.type = :type AND a.status = 'APPROVED' AND c.do_not_contact_at IS NULL
					    ORDER BY a.id LIMIT 1 FOR UPDATE OF a SKIP LOCKED
					), taken AS (
					    UPDATE action SET status = 'SENDING', result = NULL, updated_at = :now
					    WHERE id = (SELECT id FROM next) RETURNING id AS action_id, contact_id, subject, draft_text
					)
					SELECT taken.action_id, taken.subject, taken.draft_text, c.* FROM taken JOIN contact c ON c.id = taken.contact_id
					""")
				.param("type", type.name())
				.param("now", now())
				.query((rs, rowNum) -> new Outgoing(rs.getLong("action_id"), Contacts.contact(rs), rs.getString("subject"),
						rs.getString("draft_text"), today))
				.optional();
			if (next.isEmpty()) {
				status.setRollbackOnly();
			}
			return next;
		});
		changed();
		return taken;
	}

	void sent(Outgoing action, String conversationId) {
		finish(action, "SENT", null, conversationId, true);
	}

	void unclear(Outgoing action) {
		finish(action, "SENT", NOT_SURE, null, true);
	}

	/** For certain. The place of the limit is free again. */
	void notSent(Outgoing action, String reason) {
		transaction.executeWithoutResult(status -> {
			caps.giveBack(action.day(), counter(action));
			finish(action, "FAILED", reason, null, false);
		});
	}

	/** Nothing was sent, and it is tried again later. */
	void putBack(Outgoing action) {
		transaction.executeWithoutResult(status -> {
			caps.giveBack(action.day(), counter(action));
			finish(action, "APPROVED", null, null, false);
		});
	}

	int leftToday(ActionType type) {
		return Math.max(0, cap(type) - caps.used(BusinessTime.dateOf(clock.instant()), counter(type)));
	}

	boolean hasApproved(ActionType type) {
		return jdbcClient.sql("""
				SELECT EXISTS (SELECT 1 FROM action a JOIN contact c ON c.id = a.contact_id
				               WHERE a.type = :type AND a.status = 'APPROVED' AND c.do_not_contact_at IS NULL)
				""").param("type", type.name()).query(Boolean.class).single();
	}

	/** Mails that may have been answered. */
	List<Waiting> findWaiting() {
		return jdbcClient.sql("""
				SELECT id, contact_id, conversation_id FROM action
				WHERE status = 'SENT' AND type = 'EMAIL' AND conversation_id IS NOT NULL ORDER BY id
				""").query(Waiting.class).list();
	}

	/** A message that was going out when the app ended. Nobody knows whether it did. */
	@EventListener(ApplicationReadyEvent.class)
	void closeAbandoned() {
		int closed = jdbcClient.sql("""
				UPDATE action SET status = 'SENT', result = :result, sent_at = :now, updated_at = :now
				WHERE status = 'SENDING' AND type <> 'APPLY'
				""").param("result", NOT_SURE).param("now", now()).update();
		if (closed > 0) {
			log.warn("{} message(s) were interrupted; please check them", closed);
		}
	}

	private void finish(Outgoing action, String status, String result, String conversationId, boolean sent) {
		jdbcClient.sql("""
				UPDATE action SET status = :status, result = :result, conversation_id = :conversation, updated_at = :now,
				    sent_at = CASE WHEN :sent THEN CAST(:now AS timestamptz) END
				WHERE id = :id AND status = 'SENDING'
				""")
			.param("id", action.id())
			.param("status", status)
			.param("result", result, Types.VARCHAR)
			.param("conversation", conversationId, Types.VARCHAR)
			.param("sent", sent)
			.param("now", now())
			.update();
		changed();
	}

	private String counter(Outgoing action) {
		return counter(jdbcClient.sql("SELECT type FROM action WHERE id = :id")
			.param("id", action.id())
			.query(ActionType.class)
			.single());
	}

	static String counter(ActionType type) {
		return switch (type) {
			case LINKEDIN_INVITE -> "linkedin:invite";
			case LINKEDIN_MESSAGE -> "linkedin:message";
			case EMAIL -> "email";
			case APPLY -> throw new IllegalArgumentException("Applications have counters of their own");
		};
	}

	private int cap(ActionType type) {
		return switch (type) {
			case LINKEDIN_INVITE -> settings.linkedin().dailyInvites();
			case LINKEDIN_MESSAGE -> settings.linkedin().dailyMessages();
			case EMAIL -> settings.outreach().maxEmailsPerDay();
			case APPLY -> throw new IllegalArgumentException("Applications have limits of their own");
		};
	}

	private void changed() {
		publisher.publishEvent(Changed.NOW);
	}

	private OffsetDateTime now() {
		return clock.instant().atOffset(ZoneOffset.UTC);
	}

}
