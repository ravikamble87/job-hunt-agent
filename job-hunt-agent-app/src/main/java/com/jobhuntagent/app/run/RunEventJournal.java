package com.jobhuntagent.app.run;

import java.sql.Types;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.regex.Pattern;

import com.jobhuntagent.app.run.RunRepository.Attempt;
import com.jobhuntagent.app.run.RunRepository.AttemptLostException;
import com.jobhuntagent.domain.DailyStep;
import com.jobhuntagent.domain.RunEventKind;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes the events of a run. Only the attempt that owns the run can add any. */
@Repository
class RunEventJournal {

	/** Published inside the transaction; listeners should wait for the commit. */
	record EventAppended(long runId) {
	}

	/** A NUL character in JSON, but not an escaped backslash followed by the same digits. */
	private static final Pattern ESCAPED_NUL = Pattern.compile("(?<!\\\\)((?:\\\\\\\\)*)\\\\u0000");

	private final JdbcClient jdbcClient;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	private final ApplicationEventPublisher publisher;

	RunEventJournal(JdbcClient jdbcClient, JsonMapper jsonMapper, Clock clock, ApplicationEventPublisher publisher) {
		this.jdbcClient = jdbcClient;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
		this.publisher = publisher;
	}

	/** Joins the caller's transaction, so a status change and its event are stored together. */
	@Transactional
	void append(Attempt attempt, DailyStep step, RunEventKind kind, String message, Object detail) {
		insert(attempt, step, kind, message, detail);
	}

	/**
	 * Commits at once, even when a step calls it inside a transaction of its own. Otherwise the
	 * event would only show at the end of that transaction, and the run would stay locked.
	 */
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	void appendNow(Attempt attempt, DailyStep step, RunEventKind kind, String message, Object detail) {
		insert(attempt, step, kind, message, detail);
	}

	private void insert(Attempt attempt, DailyStep step, RunEventKind kind, String message, Object detail) {
		// One statement checks the owner, hands out the number and stores the event.
		int rows = jdbcClient.sql("""
				WITH run AS (
				    UPDATE daily_run SET last_event_seq = last_event_seq + 1
				    WHERE""" + RunRepository.OWNED + """
				    RETURNING id, last_event_seq
				)
				INSERT INTO run_event (run_id, step_no, seq, at, kind, message, detail)
				SELECT id, :stepNo, last_event_seq, :now, :kind, :message, CAST(:detail AS jsonb) FROM run
				""")
			.param("runId", attempt.runId())
			.param("deadlineAt", attempt.deadlineAt())
			.param("stepNo", step == null ? null : step.number(), Types.SMALLINT)
			.param("now", clock.instant().atOffset(ZoneOffset.UTC))
			.param("kind", kind.name())
			.param("message", message.replace('\0', '\uFFFD'))
			.param("detail", detail == null ? null : json(detail), Types.VARCHAR)
			.update();
		if (rows == 0) {
			throw new AttemptLostException(attempt);
		}
		publisher.publishEvent(new EventAppended(attempt.runId()));
	}

	/** PostgreSQL cannot store the NUL character, which does occur in text from outside. */
	private String json(Object detail) {
		return ESCAPED_NUL.matcher(jsonMapper.writeValueAsString(detail)).replaceAll("$1\uFFFD");
	}

}
