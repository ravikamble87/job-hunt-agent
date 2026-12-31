package com.jobhuntagent.app.run;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import com.jobhuntagent.domain.AgentRunStatus;
import com.jobhuntagent.domain.AgentType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Component;

/**
 * Runs one agent at one place: keeps its journal, and turns every way to end into a status and a
 * sentence for the user. So a problem of one agent never reaches another.
 */
@Component
public class AgentRunner {

	/** Places that are no portal. */
	public static final String WEB = "web";

	public static final String FILES = "files";

	public static final String DRAFTS = "drafts";

	private static final Logger log = LoggerFactory.getLogger(AgentRunner.class);

	public interface Work {

		/** Returns the result in one sentence, or null. */
		String run(Progress progress) throws AgentStoppedException, InterruptedException;

	}

	public record Outcome(AgentRunStatus status, String message) {

		public boolean done() {
			return status == AgentRunStatus.DONE;
		}

	}

	private final AgentRuns runs;

	private final Clock clock;

	public AgentRunner(AgentRuns runs, Clock clock) {
		this.runs = runs;
		this.clock = clock;
	}

	/** What an agent can tell while it works. */
	public class Progress {

		private final long id;

		private final RunEvents events;

		private Progress(long id) {
			this.id = id;
			this.events = runs.events(id);
		}

		public RunEvents events() {
			return events;
		}

		/** What is happening right now. */
		public void doing(String activity) {
			runs.activity(id, activity, null);
		}

		public void waiting(String activity, Duration length) {
			runs.activity(id, activity, clock.instant().plus(length));
		}

		public void found(int found, int isNew) {
			runs.count(id, found, isNew, 0);
		}

		public Instant now() {
			return clock.instant();
		}

	}

	/**
	 * Like {@link #run}, but waits until nobody works at the place. For LinkedIn, where a message
	 * may just be going out.
	 */
	public Outcome runWhenFree(String place, AgentType agent, Long runId, Work work) throws InterruptedException {
		while (runs.isBusy(place)) {
			Thread.sleep(1000);
		}
		return run(place, agent, runId, work);
	}

	/**
	 * {@code runId} is null for work beside the daily run.
	 * @throws InterruptedException if the time was up; the end of the agent is already stored then
	 */
	public Outcome run(String place, AgentType agent, Long runId, Work work) throws InterruptedException {
		Optional<Long> id = runs.start(place, agent, runId);
		if (id.isEmpty()) {
			return new Outcome(AgentRunStatus.STOPPED, "Somebody is already working on " + place + ".");
		}
		try {
			return end(id.get(), new Outcome(AgentRunStatus.DONE, work.run(new Progress(id.get()))));
		}
		catch (AgentStoppedException ex) {
			return end(id.get(), new Outcome(AgentRunStatus.STOPPED, ex.getMessage()));
		}
		catch (InterruptedException ex) {
			throw timeUp(id.get());
		}
		catch (RuntimeException ex) {
			// An interrupt can show up as any kind of error.
			if (Thread.interrupted()) {
				throw timeUp(id.get());
			}
			log.error("{} on {} failed", agent, place, ex);
			return end(id.get(),
					new Outcome(AgentRunStatus.FAILED, "Something went wrong. The log file of the app has the details."));
		}
	}

	private InterruptedException timeUp(long id) {
		end(id, new Outcome(AgentRunStatus.STOPPED, "The time was up. What I found is saved."));
		return new InterruptedException("The time was up");
	}

	private Outcome end(long id, Outcome outcome) {
		try {
			if (!outcome.done()) {
				runs.problem(id, outcome.message());
			}
			runs.finish(id, outcome.status(), outcome.message());
		}
		catch (RuntimeException ex) {
			log.warn("The end of agent run {} was not stored; it is closed at the next start", id, ex);
		}
		return outcome;
	}

}
