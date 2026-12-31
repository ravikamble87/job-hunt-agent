package com.jobhuntagent.app.outreach;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.jobhuntagent.domain.ContactSource;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionOperations;

/** All people ever found. The database refuses to delete any of them. */
@Repository
public class Contacts {

	/** {@code openActions} are messages that wait or have no reply yet. */
	record Candidate(Contact contact, int openActions, int allActions) {
	}

	private static final String COLUMNS = "c.id, c.name, c.role, c.company, c.linkedin_url, c.email, c.source, c.verified, c.connected";

	private final JdbcClient jdbcClient;

	private final TransactionOperations transaction;

	private final Clock clock;

	Contacts(JdbcClient jdbcClient, TransactionOperations transaction, Clock clock) {
		this.jdbcClient = jdbcClient;
		this.transaction = transaction;
		this.clock = clock;
	}

	/**
	 * Stores a person, or adds what is new about one who is known already by the address of the
	 * profile or by e-mail. Returns the id.
	 */
	public long save(Contact contact) {
		String profile = profile(contact.linkedinUrl());
		return transaction.execute(status -> find(profile, contact.email()).map(id -> {
			jdbcClient.sql("""
					UPDATE contact SET role = COALESCE(:role, role),
					    linkedin_url = COALESCE(linkedin_url, :profile),
					    email = CASE WHEN :verified AND CAST(:email AS varchar) IS NOT NULL
					            AND NOT EXISTS (SELECT 1 FROM contact o WHERE lower(o.email) = lower(:email) AND o.id <> :id) THEN :email ELSE email END,
					    verified = verified OR (:verified AND CAST(:email AS varchar) IS NOT NULL),
					    connected = COALESCE(CAST(:connected AS boolean), connected), updated_at = :now
					WHERE id = :id
					""")
				.param("id", id)
				.param("role", cut(contact.role(), 300), Types.VARCHAR)
				.param("profile", profile, Types.VARCHAR)
				.param("email", contact.email(), Types.VARCHAR)
				.param("verified", contact.verified())
				.param("connected", contact.connected(), Types.BOOLEAN)
				.param("now", now())
				.update();
			return id;
		}).orElseGet(() -> jdbcClient.sql("""
				INSERT INTO contact (name, role, company, linkedin_url, email, source, verified, connected, created_at, updated_at)
				VALUES (:name, :role, :company, :profile, :email, :source, :verified, :connected, :now, :now) RETURNING id
				""")
			.param("name", cut(contact.name(), 200))
			.param("role", cut(contact.role(), 300), Types.VARCHAR)
			.param("company", cut(contact.company(), 200))
			.param("profile", profile, Types.VARCHAR)
			.param("email", contact.email(), Types.VARCHAR)
			.param("source", contact.source().name())
			.param("verified", contact.verified())
			.param("connected", contact.connected(), Types.BOOLEAN)
			.param("now", now())
			.query(Long.class)
			.single()));
	}

	private Optional<Long> find(String profile, String email) {
		return jdbcClient.sql("""
				SELECT id FROM contact WHERE linkedin_url = :profile OR lower(email) = lower(:email)
				ORDER BY linkedin_url = :profile DESC NULLS LAST, id LIMIT 1
				""")
			.param("profile", profile, Types.VARCHAR)
			.param("email", email, Types.VARCHAR)
			.query(Long.class)
			.optional();
	}

	/** Everybody who may be written to; people who said no are not among them. */
	List<Candidate> findAllowed() {
		return jdbcClient.sql("SELECT " + COLUMNS + """
				, count(a.id) FILTER (WHERE a.status IN ('PROPOSED', 'APPROVED', 'SENDING', 'SENT')) AS open_actions,
				    count(a.id) AS all_actions
				FROM contact c LEFT JOIN action a ON a.contact_id = c.id
				WHERE c.do_not_contact_at IS NULL GROUP BY c.id ORDER BY c.id
				""")
			.query((rs, rowNum) -> new Candidate(contact(rs), rs.getInt("open_actions"), rs.getInt("all_actions")))
			.list();
	}

	/** For the page. {@code messages} are those that were sent. */
	record Entry(long id, String name, String role, String company, String linkedinUrl, String email, boolean verified,
			ContactSource source, boolean doNotContact, int messages) {
	}

	/** The latest first. */
	List<Entry> findAll() {
		return jdbcClient.sql("""
				SELECT c.id, c.name, c.role, c.company, c.linkedin_url, c.email, c.verified, c.source,
				    c.do_not_contact_at IS NOT NULL AS do_not_contact, count(a.id) AS messages
				FROM contact c LEFT JOIN action a ON a.contact_id = c.id AND a.sent_at IS NOT NULL
				GROUP BY c.id ORDER BY c.id DESC LIMIT 1000
				""").query(Entry.class).list();
	}

	public void doNotContact(long id) {
		jdbcClient.sql("UPDATE contact SET do_not_contact_at = COALESCE(do_not_contact_at, :now), updated_at = :now WHERE id = :id")
			.param("id", id)
			.param("now", now())
			.update();
	}

	static Contact contact(ResultSet rs) throws SQLException {
		return new Contact(rs.getLong("id"), rs.getString("name"), rs.getString("role"), rs.getString("company"),
				rs.getString("linkedin_url"), rs.getString("email"),
				ContactSource.valueOf(rs.getString("source")), rs.getBoolean("verified"),
				(Boolean) rs.getObject("connected"));
	}

	/** Without what LinkedIn adds behind it, so that a person is stored once. */
	static String profile(String url) {
		if (url == null || !url.matches("(?i)https://([a-z]+\\.)?linkedin\\.com/in/.+")) {
			return null;
		}
		return "https://www.linkedin.com/in/"
				+ url.replaceFirst("(?i)^.*?/in/", "").replaceFirst("[/?#].*", "").toLowerCase(Locale.ROOT) + "/";
	}

	private static String cut(String text, int length) {
		return (text != null && text.length() > length) ? text.substring(0, length) : text;
	}

	private OffsetDateTime now() {
		return clock.instant().atOffset(ZoneOffset.UTC);
	}

}
