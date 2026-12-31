package com.jobhuntagent.app.sweep;

import java.util.Optional;
import java.util.Set;
import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.domain.ActionStatus;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.run.AgentRuns;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jobhuntagent.app.answers.ScreeningAnswers;
import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.app.sweep.ApplicationClaims.Refused;
import com.jobhuntagent.app.sweep.ApplicationClaims.Reserved;
import com.jobhuntagent.app.sweep.ApplyActions.JobToApply;
import com.jobhuntagent.app.sweep.PortalApplier.Applied;
import com.jobhuntagent.app.sweep.PortalApplier.LeftToUser;
import com.jobhuntagent.app.sweep.PortalApplier.Ready;
import com.jobhuntagent.app.sweep.PortalApplier.Result;
import com.jobhuntagent.app.sweep.PortalApplier.Unclear;
import com.jobhuntagent.domain.AppliedBy;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.AgentRunStatus;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Applies to the jobs that the user approved, the best first, one at a time on each portal and
 * within the daily limits.
 */
@Service
class PortalApply {

	private static final Logger log = LoggerFactory.getLogger(PortalApply.class);

	/** Jobs that turn out to need the user do not use up the daily limit, but each is a visit. */
	private static final int MOST_VISITS = 10;

	private static final String NOT_SURE = "I am not sure whether it was sent. Please check on the website.";

	/** Waits until the time is over or the latch is open, and tells whether it was the latch. */
	interface Pause {

		boolean sleep(CountDownLatch stop, Duration length) throws InterruptedException;

	}

	private final Map<String, PortalApplier> appliers;

	private final PortalBrowser browser;

	private final AgentRuns runs;

	private final ApplyActions actions;

	private final ApplicationClaims claims;

	private final DailyCaps caps;

	private final AppliedElsewhere appliedElsewhere;

	private final ScreeningAnswers answers;

	private final TrackerCopy trackerCopy;

	private final List<PortalSettings> portals;

	private final JobHuntSettings.Apply settings;

	private final Clock clock;

	private final Pause pause;

	/** A latch and not an interrupt: between the click and its result nothing must be cut off. */
	private final Map<Long, CountDownLatch> stops = new ConcurrentHashMap<>();

	private final Set<Thread> working = ConcurrentHashMap.newKeySet();

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	@Autowired
	PortalApply(List<PortalApplier> appliers, PortalBrowser browser, AgentRuns runs, ApplyActions actions,
			ApplicationClaims claims, DailyCaps caps, AppliedElsewhere appliedElsewhere, ScreeningAnswers answers,
			TrackerCopy trackerCopy, JobHuntSettings settings, Clock clock) {
		this(GeneralApplier.withGeneral(appliers, settings.portals()), browser, runs, actions, claims, caps, appliedElsewhere, answers, trackerCopy,
				settings.portals(), settings.apply(), clock, (stop, length) -> stop.await(length.toMillis(), TimeUnit.MILLISECONDS));
	}

	PortalApply(List<PortalApplier> appliers, PortalBrowser browser, AgentRuns runs, ApplyActions actions,
			ApplicationClaims claims, DailyCaps caps, AppliedElsewhere appliedElsewhere, ScreeningAnswers answers,
			TrackerCopy trackerCopy, List<PortalSettings> portals, JobHuntSettings.Apply settings, Clock clock, Pause pause) {
		this.appliers = appliers.stream().collect(Collectors.toMap(PortalApplier::portal, Function.identity()));
		this.browser = browser;
		this.runs = runs;
		this.actions = actions;
		this.claims = claims;
		this.caps = caps;
		this.appliedElsewhere = appliedElsewhere;
		this.answers = answers;
		this.trackerCopy = trackerCopy;
		this.portals = portals;
		this.settings = settings;
		this.clock = clock;
		this.pause = pause;
	}

	/** Returns the portals on which it was started: those with ticked jobs on which nobody is working. */
	List<String> start() {
		List<String> started = new ArrayList<>();
		for (PortalSettings portal : portals()) {
			if (actions.approved(portal.name(), settings.minMatchScore()).isEmpty()) {
				continue;
			}
			runs.start(portal.name(), AgentType.OUTREACH_SENDER, null).ifPresent(runId -> {
				stops.put(runId, new CountDownLatch(1));
				started.add(portal.name());
				executor.execute(() -> run(portal, runId));
			});
		}
		return started;
	}

	/** Like {@link #start()} for one portal, in the thread of the caller. Empty if there is nothing to do or somebody works there. */
	Optional<AgentRunner.Outcome> apply(PortalSettings portal, long dailyRunId) {
		if (!canApply(portal) || actions.approved(portal.name(), settings.minMatchScore()).isEmpty()) {
			return Optional.empty();
		}
		return runs.start(portal.name(), AgentType.OUTREACH_SENDER, dailyRunId).map(runId -> {
			stops.put(runId, new CountDownLatch(1));
			working.add(Thread.currentThread());
			try {
				return run(portal, runId);
			}
			finally {
				working.remove(Thread.currentThread());
			}
		});
	}

	/** True between the start and the end of its work, in which it must not be interrupted. */
	boolean isWorking(Thread thread) {
		return working.contains(thread);
	}

	boolean canApply(PortalSettings portal) {
		return portal.enabled() && appliers.containsKey(portal.name());
	}

	/** Applications that the agent may still send today. */
	int leftToday() {
		return portals().stream().mapToInt(this::leftToday).sum();
	}

	/** Ends after the job that is being applied to. */
	void stopAll() {
		stops.values().forEach(CountDownLatch::countDown);
	}

	/** Gives an application that is just being sent the time to finish. */
	@PreDestroy
	void close() throws InterruptedException {
		stopAll();
		executor.shutdown();
		if (!executor.awaitTermination(20, TimeUnit.SECONDS)) {
			executor.shutdownNow();
		}
	}

	private List<PortalSettings> portals() {
		return portals.stream().filter(this::canApply).toList();
	}

	private int leftToday(PortalSettings portal) {
		LocalDate today = BusinessTime.dateOf(clock.instant());
		int here = portal.dailyLimit(settings) - caps.used(today, ApplicationClaims.counter(portal.name()));
		int total = (settings.totalDailyCap() == 0) ? here
				: settings.totalDailyCap() - caps.used(today, ApplicationClaims.TOTAL);
		return Math.max(0, Math.min(here, total));
	}

	private AgentRunner.Outcome run(PortalSettings portal, long runId) {
		AgentRunStatus status = AgentRunStatus.DONE;
		String message;
		try {
			message = applyToTicked(portal, runId, stops.get(runId));
		}
		catch (AgentStoppedException ex) {
			status = AgentRunStatus.STOPPED;
			message = ex.getMessage();
		}
		catch (InterruptedException ex) {
			status = AgentRunStatus.FAILED;
			message = "The app was closed halfway.";
			// Otherwise the interrupt would break the database connection used next.
			Thread.interrupted();
		}
		catch (RuntimeException ex) {
			log.error("Applying on {} failed", portal.name(), ex);
			status = AgentRunStatus.FAILED;
			message = "Something went wrong. The log file of the app has the details.";
		}
		stops.remove(runId);
		// Not after a failure: the app may be closing.
		if (status != AgentRunStatus.FAILED) {
			trackerCopy.writeAfterRun(runs.events(runId));
		}
		try {
			if (status != AgentRunStatus.DONE) {
				runs.problem(runId, message);
			}
			runs.finish(runId, status, message);
		}
		catch (RuntimeException ex) {
			log.warn("The end of portal run {} was not stored; it is closed at the next start", runId, ex);
		}
		return new AgentRunner.Outcome(status, message);
	}

	/** Returns what came out, for the user. */
	private String applyToTicked(PortalSettings portal, long runId, CountDownLatch stop)
			throws AgentStoppedException, InterruptedException {
		RunEvents events = runs.events(runId);
		runs.activity(runId, "Checking where you applied before.", null);
		int known;
		try {
			known = appliedElsewhere.remember();
		}
		catch (IllegalStateException ex) {
			log.warn("Nothing is applied to", ex);
			throw new AgentStoppedException("I cannot read the lists of your earlier applications, so I do not apply.");
		}
		if (known > 0) {
			events.say("I learned about " + known + " earlier applications, so that I do not repeat them.");
		}
		List<JobToApply> jobs = actions.approved(portal.name(), settings.minMatchScore());
		if (leftToday(portal) == 0) {
			return "Today's limit is reached. The ticks stay for tomorrow.";
		}
		if (jobs.isEmpty()) {
			return "You had applied to all of them already.";
		}
		int sent = 0;
		int left = 0;
		int visits = 0;
		try (ApplyTab tab = browser.openTabToApply(portal.url())) {
			for (JobToApply job : jobs) {
				if (leftToday(portal) == 0) {
					events.say("Today's limit for " + portal.name() + " is reached. The other ticks stay for tomorrow.");
					break;
				}
				if (visits == MOST_VISITS) {
					events.say("I opened " + visits + " jobs, that is enough for now.");
					break;
				}
				if (visits > 0 && rest(portal, runId, stop) || stop.getCount() == 0) {
					events.say("You stopped me. The other ticks stay.");
					break;
				}
				visits++;
				runs.activity(runId, "Applying to \"" + job.title() + "\".", null);
				switch (apply(portal, appliers.get(portal.name()), tab, job, events)) {
					case Applied applied -> sent++;
					case LeftToUser other -> left++;
					case Unclear unclear -> throw new AgentStoppedException("I am not sure whether \"" + job.title()
							+ "\" was sent. Please look on " + portal.name() + ". I will not try it again.");
				}
			}
		}
		return sent + " sent, " + left + " left to you.";
	}

	private Result apply(PortalSettings portal, PortalApplier applier, ApplyTab tab, JobToApply job, RunEvents events)
			throws AgentStoppedException, InterruptedException {
		switch (applier.prepare(tab, job.url())) {
			case Applied applied -> {
				claims.recordApplied(job.id(), portal.name(), job.fingerprint(), BusinessTime.dateOf(clock.instant()),
						AppliedBy.IMPORT);
				actions.finish(job.fingerprint(), ActionStatus.DONE, "You had already applied to it.");
				events.say("You had already applied to \"" + job.title() + "\".");
				return new LeftToUser("You had already applied to it.");
			}
			case LeftToUser other -> {
				return leave(job, other.reason(), events);
			}
			case Ready ready -> {
			}
		}
		return switch (claims.reserve(job.id(), portal.name(), job.fingerprint(), portal.dailyLimit(settings),
				settings.totalDailyCap())) {
			case Refused refused -> {
				events.say("I skip \"" + job.title() + "\": " + refused.reason() + ".");
				yield new LeftToUser(refused.reason());
			}
			case Reserved reserved -> submit(applier, tab, job, reserved.claimId(), events);
		};
	}

	/** From here on something may be sent, so every error keeps the claim. */
	private Result submit(PortalApplier applier, ApplyTab tab, JobToApply job, long claimId, RunEvents events)
			throws AgentStoppedException, InterruptedException {
		Result result = null;
		try {
			result = applier.submit(tab, job.url(), answers::answer, events);
		}
		finally {
			if (result == null) {
				// An interrupt would break the database connection.
				boolean interrupted = Thread.interrupted();
				claims.markUnconfirmed(claimId);
				actions.finish(job.fingerprint(), ActionStatus.FAILED, NOT_SURE);
				if (interrupted) {
					Thread.currentThread().interrupt();
				}
			}
		}
		switch (result) {
			case Applied applied -> {
				claims.confirm(claimId);
				actions.finish(job.fingerprint(), ActionStatus.DONE, "The website confirmed it.");
				events.say("I applied to \"" + job.title() + "\" at " + job.company() + ".");
			}
			case LeftToUser other -> {
				claims.release(claimId);
				leave(job, other.reason(), events);
			}
			case Unclear unclear -> {
				claims.markUnconfirmed(claimId);
				actions.finish(job.fingerprint(), ActionStatus.FAILED, NOT_SURE);
				events.say(unclear.reason());
			}
		}
		return result;
	}

	private LeftToUser leave(JobToApply job, String reason, RunEvents events) {
		actions.finish(job.fingerprint(), ActionStatus.FAILED, reason);
		events.say("I leave \"" + job.title() + "\" to you. " + reason);
		return new LeftToUser(reason);
	}

	/** True if the user stopped it. */
	private boolean rest(PortalSettings portal, long runId, CountDownLatch stop) throws InterruptedException {
		Duration length = Duration.ofMillis(ThreadLocalRandom.current()
			.nextLong(portal.minDelaySeconds() * 1000L, portal.maxDelaySeconds() * 1000L + 1));
		runs.activity(runId, "Waiting before the next job, so that the website is not rushed.", clock.instant().plus(length));
		return pause.sleep(stop, length);
	}

}
