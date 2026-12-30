package com.jobhuntagent.app.sweep;

import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import com.jobhuntagent.app.run.RecordedEvents;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.domain.PortalRunPurpose;
import com.jobhuntagent.domain.PortalRunStatus;
import com.jobhuntagent.domain.RunEventKind;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** What the agent did on the portals, and the journals of it. */
@Repository
class PortalRuns {

	private static final Logger log = LoggerFactory.getLogger(PortalRuns.class);

	/** The numbers are counted up while the run is going on. */
	record PortalRun(long id, String portal, PortalRunPurpose purpose, PortalRunStatus status, String message, int jobsFound, int jobsNew,
			int jobsRead, int jobsToRead, String activity, Instant activityUntil, Instant startedAt, Instant finishedAt) {
	}

	record Event(long id, Instant at, RunEventKind kind, String message, JsonNode detail) {
	}

	private final JdbcClient jdbcClient;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	PortalRuns(JdbcClient jdbcClient, JsonMapper jsonMapper, Clock clock) {
		this.jdbcClient = jdbcClient;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	/** Empty if somebody is already working on this portal. */
	Optional<Long> start(String portal, PortalRunPurpose purpose) {
		return jdbcClient.sql("""
				INSERT INTO portal_run (portal, purpose, status, started_at) VALUES (:portal, :purpose, 'RUNNING', :now)
				ON CONFLICT (portal) WHERE status = 'RUNNING' DO NOTHING RETURNING id
				""").param("portal", portal).param("purpose", purpose.name()).param("now", now()).query(Long.class).optional();
	}

	void count(long id, int found, int isNew, int read) {
		jdbcClient.sql("""
				UPDATE portal_run SET jobs_found = jobs_found + :found, jobs_new = jobs_new + :new,
				    jobs_read = jobs_read + :read
				WHERE id = :id
				""").param("id", id).param("found", found).param("new", isNew).param("read", read).update();
	}

	void planToRead(long id, int jobs) {
		jdbcClient.sql("UPDATE portal_run SET jobs_to_read = :jobs WHERE id = :id").param("id", id).param("jobs", jobs).update();
	}

	/** What is happening right now. {@code until} is null unless the end is known. */
	void activity(long id, String activity, Instant until) {
		jdbcClient.sql("UPDATE portal_run SET activity = :activity, activity_until = :until WHERE id = :id")
			.param("id", id)
			.param("activity", activity)
			.param("until", (until != null) ? until.atOffset(ZoneOffset.UTC) : null, Types.TIMESTAMP_WITH_TIMEZONE)
			.update();
	}

	void finish(long id, PortalRunStatus status, String message) {
		jdbcClient
			.sql("""
					UPDATE portal_run SET status = :status, message = :message, finished_at = :now, activity = NULL,
					    activity_until = NULL
					WHERE id = :id AND status = 'RUNNING'
					""")
			.param("id", id)
			.param("status", status.name())
			.param("message", message)
			.param("now", now())
			.update();
	}

	/** A run that is still going on when the app starts was cut off. */
	@EventListener(ApplicationReadyEvent.class)
	void closeAbandoned() {
		jdbcClient.sql("""
				UPDATE portal_run SET status = 'FAILED', message = 'The app was closed halfway.', finished_at = :now,
				    activity = NULL, activity_until = NULL
				WHERE status = 'RUNNING'
				""").param("now", now()).update();
	}

	/** The latest search and the latest applying of each portal since {@code since}. */
	List<PortalRun> findLatest(Instant since) {
		return jdbcClient.sql("""
				SELECT DISTINCT ON (portal, purpose) id, portal, purpose, status, message, jobs_found, jobs_new, jobs_read,
				    jobs_to_read, activity, activity_until, started_at, finished_at
				FROM portal_run WHERE started_at >= :since ORDER BY portal, purpose, id DESC
				""").param("since", since.atOffset(ZoneOffset.UTC)).query(PortalRun.class).list();
	}

	List<Event> findEvents(long runId, long after) {
		return jdbcClient.sql("""
				SELECT id, at, kind, message, detail FROM portal_run_event
				WHERE portal_run_id = :run AND id > :after ORDER BY id
				""")
			.param("run", runId)
			.param("after", after)
			.query((rs, rowNum) -> new Event(rs.getLong("id"), rs.getTimestamp("at").toInstant(),
					RunEventKind.valueOf(rs.getString("kind")), rs.getString("message"),
					(rs.getString("detail") != null) ? jsonMapper.readTree(rs.getString("detail")) : null))
			.list();
	}

	RunEvents events(long runId) {
		return new RecordedEvents() {

			@Override
			protected void append(RunEventKind kind, String message, Object detail) {
				try {
					insert(runId, kind, message, detail);
				}
				catch (RuntimeException ex) {
					// Only the type: the message of a database error can repeat the content of the row.
					log.warn("An event of portal run {} was not stored: {}", runId, ex.getClass().getName());
				}
			}

		};
	}

	void problem(long runId, String message) {
		insert(runId, RunEventKind.PROBLEM, message, null);
	}

	private void insert(long runId, RunEventKind kind, String message, Object detail) {
		jdbcClient.sql("""
				INSERT INTO portal_run_event (portal_run_id, at, kind, message, detail)
				VALUES (:run, :now, :kind, :message, CAST(:detail AS jsonb))
				""")
			.param("run", runId)
			.param("now", now())
			.param("kind", kind.name())
			.param("message", message)
			.param("detail", (detail != null) ? jsonMapper.writeValueAsString(detail) : null)
			.update();
	}

	private OffsetDateTime now() {
		return clock.instant().atOffset(ZoneOffset.UTC);
	}

}
