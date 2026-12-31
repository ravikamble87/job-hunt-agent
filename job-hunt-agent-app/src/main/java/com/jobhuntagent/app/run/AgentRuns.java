package com.jobhuntagent.app.run;

import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.AgentRunStatus;
import com.jobhuntagent.domain.RunEventKind;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** What each agent did, and the journal of it. One agent works at a place at a time. */
@Repository
public class AgentRuns {

	private static final Logger log = LoggerFactory.getLogger(AgentRuns.class);

	/** A NUL character in JSON, but not an escaped backslash followed by the same digits. */
	private static final Pattern ESCAPED_NUL = Pattern.compile("(?<!\\\\)((?:\\\\\\\\)*)\\\\u0000");

	/** The numbers are counted up while the run is going on. */
	public record AgentRun(long id, Long runId, String portal, AgentType agent, AgentRunStatus status, String message, int jobsFound, int jobsNew,
			int jobsRead, int jobsToRead, String activity, Instant activityUntil, Instant startedAt, Instant finishedAt) {
	}

	public record Event(long id, Instant at, RunEventKind kind, String message, JsonNode detail) {
	}

	private final JdbcClient jdbcClient;

	private final JsonMapper jsonMapper;

	private final Clock clock;

	private final ApplicationEventPublisher publisher;

	AgentRuns(JdbcClient jdbcClient, JsonMapper jsonMapper, Clock clock, ApplicationEventPublisher publisher) {
		this.publisher = publisher;
		this.jdbcClient = jdbcClient;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	/** Empty if somebody is already working there. {@code runId} is null for work beside the daily run. */
	public Optional<Long> start(String portal, AgentType agent, Long runId) {
		Optional<Long> id = jdbcClient.sql("""
				INSERT INTO agent_run (portal, agent, run_id, status, started_at)
				VALUES (:portal, :agent, CAST(:runId AS bigint), 'RUNNING', :now)
				ON CONFLICT (portal) WHERE status = 'RUNNING' DO NOTHING RETURNING id
				""").param("portal", portal).param("agent", agent.name()).param("runId", runId).param("now", now()).query(Long.class).optional();
		publisher.publishEvent(Changed.NOW);
		return id;
	}

	boolean isBusy(String place) {
		return jdbcClient.sql("SELECT EXISTS (SELECT 1 FROM agent_run WHERE portal = :place AND status = 'RUNNING')")
			.param("place", place)
			.query(Boolean.class)
			.single();
	}

	/** Then LinkedIn belongs to its phases. */
	public boolean isDailyRunGoingOn() {
		return jdbcClient.sql("SELECT EXISTS (SELECT 1 FROM daily_run WHERE status = 'RUNNING')").query(Boolean.class).single();
	}

	public void count(long id, int found, int isNew, int read) {
		jdbcClient.sql("""
				UPDATE agent_run SET jobs_found = jobs_found + :found, jobs_new = jobs_new + :new,
				    jobs_read = jobs_read + :read
				WHERE id = :id
				""").param("id", id).param("found", found).param("new", isNew).param("read", read).update();
		publisher.publishEvent(Changed.NOW);
	}

	public void planToRead(long id, int jobs) {
		jdbcClient.sql("UPDATE agent_run SET jobs_to_read = :jobs WHERE id = :id").param("id", id).param("jobs", jobs).update();
		publisher.publishEvent(Changed.NOW);
	}

	/** What is happening right now. {@code until} is null unless the end is known. */
	public void activity(long id, String activity, Instant until) {
		jdbcClient.sql("UPDATE agent_run SET activity = :activity, activity_until = :until WHERE id = :id")
			.param("id", id)
			.param("activity", activity)
			.param("until", (until != null) ? until.atOffset(ZoneOffset.UTC) : null, Types.TIMESTAMP_WITH_TIMEZONE)
			.update();
		publisher.publishEvent(Changed.NOW);
	}

	public void finish(long id, AgentRunStatus status, String message) {
		jdbcClient
			.sql("""
					UPDATE agent_run SET status = :status, message = :message, finished_at = :now, activity = NULL,
					    activity_until = NULL
					WHERE id = :id AND status = 'RUNNING'
					""")
			.param("id", id)
			.param("status", status.name())
			.param("message", message)
			.param("now", now())
			.update();
		publisher.publishEvent(Changed.NOW);
	}

	/** A run that is still going on when the app starts was cut off. */
	@EventListener(ApplicationReadyEvent.class)
	public void closeAbandoned() {
		jdbcClient.sql("""
				UPDATE agent_run SET status = 'FAILED', message = 'The app was closed halfway.', finished_at = :now,
				    activity = NULL, activity_until = NULL
				WHERE status = 'RUNNING'
				""").param("now", now()).update();
	}

	/** The latest run of each agent at each place since {@code since}. */
	public List<AgentRun> findLatest(Instant since) {
		return jdbcClient.sql("""
				SELECT DISTINCT ON (portal, agent) id, run_id, portal, agent, status, message, jobs_found, jobs_new, jobs_read,
				    jobs_to_read, activity, activity_until, started_at, finished_at
				FROM agent_run WHERE started_at >= :since ORDER BY portal, agent, id DESC
				""").param("since", since.atOffset(ZoneOffset.UTC)).query(AgentRun.class).list();
	}

	public List<AgentRun> findOfRun(long runId) {
		return jdbcClient.sql("""
				SELECT id, run_id, portal, agent, status, message, jobs_found, jobs_new, jobs_read, jobs_to_read, activity,
				    activity_until, started_at, finished_at
				FROM agent_run WHERE run_id = :runId ORDER BY id
				""").param("runId", runId).query(AgentRun.class).list();
	}

	public List<Event> findEvents(long runId, long after) {
		return jdbcClient.sql("""
				SELECT id, at, kind, message, detail FROM run_event
				WHERE agent_run_id = :run AND id > :after ORDER BY id
				""")
			.param("run", runId)
			.param("after", after)
			.query((rs, rowNum) -> new Event(rs.getLong("id"), rs.getTimestamp("at").toInstant(),
					RunEventKind.valueOf(rs.getString("kind")), rs.getString("message"),
					(rs.getString("detail") != null) ? jsonMapper.readTree(rs.getString("detail")) : null))
			.list();
	}

	public RunEvents events(long runId) {
		return new RecordedEvents() {

			@Override
			protected void append(RunEventKind kind, String message, Object detail) {
				try {
					insert(runId, kind, message, detail);
				}
				catch (RuntimeException ex) {
					// Only the type: the message of a database error can repeat the content of the row.
					log.warn("An event of agent run {} was not stored: {}", runId, ex.getClass().getName());
				}
			}

		};
	}

	public void problem(long runId, String message) {
		insert(runId, RunEventKind.PROBLEM, message, null);
	}

	private void insert(long runId, RunEventKind kind, String message, Object detail) {
		jdbcClient.sql("""
				INSERT INTO run_event (agent_run_id, at, kind, message, detail)
				VALUES (:run, :now, :kind, :message, CAST(:detail AS jsonb))
				""")
			.param("run", runId)
			.param("now", now())
			.param("kind", kind.name())
			.param("message", message.replace('\0', '\uFFFD'))
			.param("detail", (detail != null) ? json(detail) : null)
			.update();
	}

	/** PostgreSQL cannot store the NUL character, which does occur in text from outside. */
	private String json(Object detail) {
		return ESCAPED_NUL.matcher(jsonMapper.writeValueAsString(detail)).replaceAll("$1\uFFFD");
	}

	private OffsetDateTime now() {
		return clock.instant().atOffset(ZoneOffset.UTC);
	}

}
