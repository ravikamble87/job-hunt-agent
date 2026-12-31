package com.jobhuntagent.app.outreach;

import java.util.Arrays;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import com.jobhuntagent.app.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** The promises the database itself keeps about actions and contacts. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class ActionSchemaTest {

	private final JdbcClient jdbcClient;

	@Autowired
	ActionSchemaTest(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	@ParameterizedTest
	@CsvSource({ "ck_action_type, ActionType", "ck_action_status, ActionStatus", "ck_action_history_status, ActionStatus",
			"ck_action_reply, ReplyKind", "ck_contact_source, ContactSource", "ck_job_posting_source, JobSource",
			"ck_job_posting_work_mode, WorkMode", "ck_verification_verdict, Verdict",
			"ck_verification_task_type, LlmTask" })
	void checkConstraintMatchesTheJavaEnum(String constraint, String enumName) throws Exception {
		String definition = jdbcClient.sql("SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = :name"
				+ " AND connamespace = current_schema()::regnamespace").param("name", constraint).query(String.class).single();

		assertThat(Pattern.compile("'([^']+)'").matcher(definition).results().map((MatchResult match) -> match.group(1)))
			.containsExactlyInAnyOrderElementsOf(
					Arrays.stream(Class.forName("com.jobhuntagent.domain." + enumName).getEnumConstants())
						.map(value -> ((Enum<?>) value).name())
						.toList());
	}

	@Test
	void aJobHasOneApplicationAndOneContact() {
		long job = insertJob();
		link(insertAction("APPLY", null), job, "APPLY");
		link(insertAction("EMAIL", insertContact("a@example.com")), job, "OUTREACH");

		long second = insertAction("LINKEDIN_INVITE", insertContact("b@example.com"));
		assertThatExceptionOfType(DuplicateKeyException.class).isThrownBy(() -> link(second, job, "OUTREACH"));
	}

	@Test
	void everyChangeOfTheStatusIsRemembered() {
		insertAction("APPLY", null);
		jdbcClient.sql("UPDATE action SET status = 'FAILED', result = 'Closed.'").update();
		jdbcClient.sql("UPDATE action SET result = 'Closed!'").update();

		assertThat(jdbcClient.sql("SELECT status || coalesce(note, '') FROM action_history ORDER BY id").query(String.class).list())
			.containsExactly("PROPOSED", "FAILEDClosed.");
		assertThatExceptionOfType(DuplicateKeyException.class).isThrownBy(() -> insertAction("APPLY", null));
	}

	@Test
	void contactsAreNeverDeleted() {
		insertContact("a@example.com");

		assertThatExceptionOfType(DataAccessException.class)
			.isThrownBy(() -> jdbcClient.sql("DELETE FROM contact").update())
			.withMessageContaining("never deleted");
	}

	@Test
	void actionsAreNeverDeleted() {
		insertAction("APPLY", null);

		assertThatExceptionOfType(DataAccessException.class)
			.isThrownBy(() -> jdbcClient.sql("DELETE FROM action").update())
			.withMessageContaining("never deleted");
	}

	@Test
	void anOpenActionCannotBeArchived() {
		insertAction("APPLY", null);

		assertThatExceptionOfType(DataAccessException.class)
			.isThrownBy(() -> jdbcClient.sql("UPDATE action SET archived_at = now()").update())
			.withMessageContaining("ck_action_archived");
	}

	@Test
	void aMessageNeedsAContact() {
		assertThatExceptionOfType(DataAccessException.class).isThrownBy(() -> insertAction("EMAIL", null))
			.withMessageContaining("ck_action_contact");
	}

	@Test
	void aModelCannotVerifyItself() {
		assertThatExceptionOfType(DataAccessException.class).isThrownBy(() -> jdbcClient.sql("""
				INSERT INTO verification (subject, agent, producer_model, verifier_model, verdict, problems, created_at)
				VALUES ('job:1', 'JOB_SCORER', 'ollama:x', 'ollama:x', 'PASSED', '[]', now())
				""").update()).withMessageContaining("ck_verification_other_model");
	}

	private long insertJob() {
		return id("""
				INSERT INTO job_posting (portal, external_id, url, title, company, fingerprint)
				VALUES ('alpha', '1', 'https://alpha.example.com/1', 'Lead', 'Acme', 'acme|lead|pune') RETURNING id
				""");
	}

	private long insertContact(String email) {
		return jdbcClient.sql("""
				INSERT INTO contact (name, company, email, source, created_at, updated_at)
				VALUES ('Kim', 'Acme', :email, 'MANUAL', now(), now()) RETURNING id
				""").param("email", email).query(Long.class).single();
	}

	private long insertAction(String type, Long contact) {
		return jdbcClient.sql("""
				INSERT INTO action (type, contact_id, draft_text, fingerprint, created_at, updated_at)
				VALUES (:type, CAST(:contact AS bigint), 'Hello', CASE WHEN :type = 'APPLY' THEN 'acme|lead|pune' END, now(), now()) RETURNING id
				""").param("type", type).param("contact", contact).query(Long.class).single();
	}

	private void link(long action, long job, String kind) {
		jdbcClient.sql("INSERT INTO action_job (action_id, job_id, kind) VALUES (:action, :job, :kind)")
			.param("action", action)
			.param("job", job)
			.param("kind", kind)
			.update();
	}

	private long id(String sql) {
		return jdbcClient.sql(sql).query(Long.class).single();
	}

}
