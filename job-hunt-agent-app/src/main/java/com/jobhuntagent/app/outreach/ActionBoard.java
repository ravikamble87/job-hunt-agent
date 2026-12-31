package com.jobhuntagent.app.outreach;

import java.sql.Types;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.jobhuntagent.app.mail.MailSender;
import com.jobhuntagent.app.outreach.ActionView.HistoryEntry;
import com.jobhuntagent.app.outreach.ActionView.Job;
import com.jobhuntagent.app.outreach.ActionView.Person;
import com.jobhuntagent.app.run.Changed;
import com.jobhuntagent.app.settings.LinkedInSettings;
import com.jobhuntagent.domain.ActionStatus;
import com.jobhuntagent.domain.ActionType;
import com.jobhuntagent.domain.ReplyKind;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionOperations;

import static com.jobhuntagent.domain.ActionStatus.APPROVED;
import static com.jobhuntagent.domain.ActionStatus.CLOSED;
import static com.jobhuntagent.domain.ActionStatus.DONE;
import static com.jobhuntagent.domain.ActionStatus.FAILED;
import static com.jobhuntagent.domain.ActionStatus.PROPOSED;
import static com.jobhuntagent.domain.ActionStatus.REJECTED;
import static com.jobhuntagent.domain.ActionStatus.SENT;

/**
 * What the user decides about actions. Each change names the states it is allowed from, in the
 * statement itself, so that a click cannot change something that is just being sent.
 */
@Repository
class ActionBoard {

	private static final int MOST_TEXT = 5000;

	private final JdbcClient jdbcClient;

	private final TransactionOperations transaction;

	private final Contacts contacts;

	private final Outbox outbox;

	private final MailSender mail;

	private final SendWindow window;

	private final LinkedInSettings linkedIn;

	private final Clock clock;

	private final ApplicationEventPublisher publisher;

	ActionBoard(JdbcClient jdbcClient, TransactionOperations transaction, Contacts contacts, Outbox outbox, MailSender mail,
			SendWindow window, LinkedInSettings linkedIn, Clock clock, ApplicationEventPublisher publisher) {
		this.jdbcClient = jdbcClient;
		this.transaction = transaction;
		this.contacts = contacts;
		this.outbox = outbox;
		this.mail = mail;
		this.window = window;
		this.linkedIn = linkedIn;
		this.clock = clock;
		this.publisher = publisher;
	}

	/** What needs the user comes first, and the best job first in it. */
	List<ActionView> find(boolean archived) {
		Map<Long, List<Job>> jobs = jdbcClient.sql("""
				SELECT aj.action_id, p.id, p.title, p.company, p.url, p.portal, p.score
				FROM action_job aj JOIN job_posting p ON p.id = aj.job_id JOIN action a ON a.id = aj.action_id
				WHERE (a.archived_at IS NOT NULL) = :archived ORDER BY p.score DESC NULLS LAST, p.id
				""")
			.param("archived", archived)
			.query((rs, rowNum) -> Map.entry(rs.getLong("action_id"), new Job(rs.getLong("id"), rs.getString("title"),
					rs.getString("company"), rs.getString("url"), rs.getString("portal"), rs.getObject("score", Integer.class))))
			.list()
			.stream()
			.collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
		Map<ActionType, String> waiting = Arrays.stream(ActionType.values())
			.collect(Collectors.toMap(type -> type, type -> waitingFor(type)));
		return jdbcClient.sql("""
				SELECT a.*, c.name, c.role, c.company, c.linkedin_url, c.email, c.do_not_contact_at IS NOT NULL AS silent
				FROM action a LEFT JOIN contact c ON c.id = a.contact_id
				WHERE (a.archived_at IS NOT NULL) = :archived
				ORDER BY array_position(ARRAY['PROPOSED', 'FAILED', 'APPROVED', 'SENDING', 'SENT', 'DONE', 'REJECTED', 'CLOSED'], a.status::text),
				    (SELECT max(p.score) FROM action_job aj JOIN job_posting p ON p.id = aj.job_id WHERE aj.action_id = a.id) DESC NULLS LAST,
				    a.id DESC
				LIMIT 1000
				""")
			.param("archived", archived)
			.query((rs, rowNum) -> {
				ActionType type = ActionType.valueOf(rs.getString("type"));
				ActionStatus status = ActionStatus.valueOf(rs.getString("status"));
				String reply = rs.getString("reply");
				OffsetDateTime sentAt = rs.getObject("sent_at", OffsetDateTime.class);
				Person person = (rs.getObject("contact_id") == null) ? null
						: new Person(rs.getLong("contact_id"), rs.getString("name"), rs.getString("role"), rs.getString("company"),
								rs.getString("linkedin_url"), rs.getString("email"), rs.getBoolean("silent"));
				return new ActionView(rs.getLong("id"), type, status, rs.getString("subject"), rs.getString("draft_text"),
						rs.getString("warning"), rs.getString("result"),
						(status == APPROVED && !waiting.get(type).isEmpty()) ? waiting.get(type) : null, person,
						jobs.getOrDefault(rs.getLong("id"), List.of()),
						rs.getObject("created_at", OffsetDateTime.class).toInstant(), (sentAt != null) ? sentAt.toInstant() : null,
						(reply != null) ? ReplyKind.valueOf(reply) : null, rs.getString("reply_summary"));
			})
			.list();
	}

	/** Empty if nothing is in the way. */
	private String waitingFor(ActionType type) {
		if (type == ActionType.APPLY) {
			return "";
		}
		if (type == ActionType.EMAIL && !mail.connected()) {
			return "Waiting for the Gmail connection.";
		}
		if (outbox.leftToday(type) == 0) {
			return "Today's limit is reached. It goes out on the next day.";
		}
		return window.isOpen() ? "" : window.describe();
	}

	List<HistoryEntry> history(long id) {
		return jdbcClient.sql("SELECT status, note, at FROM action_history WHERE action_id = :id ORDER BY id")
			.param("id", id)
			.query(HistoryEntry.class)
			.list();
	}

	/** Those of {@code ids} that can be approved. Returns how many that were. */
	int approve(Collection<Long> ids) {
		return change(ids, APPROVED, List.of(PROPOSED, REJECTED, FAILED), """
				AND NOT EXISTS (SELECT 1 FROM contact c WHERE c.id = contact_id AND c.do_not_contact_at IS NOT NULL)
				""");
	}

	int reject(long id) {
		return change(List.of(id), REJECTED, List.of(PROPOSED, APPROVED, FAILED), "");
	}

	/** Takes a decision back. */
	int undo(long id) {
		return change(List.of(id), PROPOSED, List.of(APPROVED, REJECTED), "");
	}

	/** The user needs it no more. */
	int close(long id) {
		return change(List.of(id), CLOSED, List.of(SENT, DONE, FAILED, REJECTED), "");
	}

	private int change(Collection<Long> ids, ActionStatus to, List<ActionStatus> from, String condition) {
		int rows = ids.isEmpty() ? 0 : jdbcClient.sql("""
				UPDATE action SET status = :to, updated_at = :now, archived_at = CASE WHEN :to = 'CLOSED' THEN CAST(:now AS timestamptz) END
				WHERE id IN (:ids) AND status IN (:from) AND archived_at IS NULL
				""" + condition)
			.param("to", to.name())
			.param("from", from.stream().map(ActionStatus::name).toList())
			.param("ids", ids)
			.param("now", now())
			.update();
		publisher.publishEvent(Changed.NOW);
		return rows;
	}

	/**
	 * The user has written it, so the doubts about the draft are gone.
	 * @throws IllegalArgumentException if the text cannot be sent; the message is for the user
	 */
	boolean edit(long id, String subject, String text) {
		ActionType type = jdbcClient.sql("SELECT type FROM action WHERE id = :id AND type <> 'APPLY'")
			.param("id", id)
			.query(ActionType.class)
			.optional()
			.orElse(null);
		if (type == null) {
			return false;
		}
		int most = (type == ActionType.LINKEDIN_INVITE) ? linkedIn.connectionNoteMaxChars() : MOST_TEXT;
		if (text == null || text.isBlank() || text.strip().length() > most) {
			throw new IllegalArgumentException("The text must have 1 to " + most + " characters.");
		}
		int rows = jdbcClient.sql("""
				UPDATE action SET draft_text = :text, subject = CASE WHEN type = 'EMAIL' THEN :subject END, warning = NULL, updated_at = :now
				WHERE id = :id AND status IN ('PROPOSED', 'APPROVED', 'FAILED', 'REJECTED') AND archived_at IS NULL
				""")
			.param("id", id)
			.param("text", text.strip())
			.param("subject", (subject != null) ? subject.strip() : null, Types.VARCHAR)
			.param("now", now())
			.update();
		publisher.publishEvent(Changed.NOW);
		return rows == 1;
	}

	/** Somebody answered. After a "no" nobody writes to that person again. */
	boolean replied(long id, ReplyKind kind, String summary) {
		boolean known = transaction.execute(status -> {
			Long contact = jdbcClient.sql("""
					UPDATE action SET status = 'DONE', reply = :reply, reply_summary = left(:summary, 1000), replied_at = :now,
					    updated_at = :now
					WHERE id = :id AND status IN ('SENT', 'DONE', 'CLOSED') AND contact_id IS NOT NULL RETURNING contact_id
					""")
				.param("id", id)
				.param("reply", kind.name())
				.param("summary", summary, Types.VARCHAR)
				.param("now", now())
				.query(Long.class)
				.optional()
				.orElse(null);
			if (contact != null && kind == ReplyKind.NOT_INTERESTED) {
				silence(contact);
			}
			return contact != null;
		});
		publisher.publishEvent(Changed.NOW);
		return known;
	}

	/** Nobody writes to this person again, also not what was approved already. */
	void silence(long contactId) {
		transaction.executeWithoutResult(status -> {
			contacts.doNotContact(contactId);
			jdbcClient.sql("""
					UPDATE action SET status = 'REJECTED', result = 'They do not want messages.', updated_at = :now
					WHERE contact_id = :contact AND status IN ('PROPOSED', 'APPROVED', 'FAILED')
					""").param("contact", contactId).param("now", now()).update();
		});
		publisher.publishEvent(Changed.NOW);
	}

	/** It came back, so nobody has read it. */
	void undelivered(long id) {
		jdbcClient.sql("""
				UPDATE action SET status = 'FAILED', result = 'The mail came back. The address does not work.', updated_at = :now
				WHERE id = :id AND status = 'SENT'
				""").param("id", id).param("now", now()).update();
		jdbcClient.sql("""
				UPDATE contact SET verified = false, updated_at = :now WHERE id = (SELECT contact_id FROM action WHERE id = :id)
				""").param("id", id).param("now", now()).update();
		publisher.publishEvent(Changed.NOW);
	}

	private OffsetDateTime now() {
		return clock.instant().atOffset(ZoneOffset.UTC);
	}

}
