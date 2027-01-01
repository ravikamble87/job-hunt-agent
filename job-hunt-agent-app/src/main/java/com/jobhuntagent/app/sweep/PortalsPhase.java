package com.jobhuntagent.app.sweep;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.AgentRunner.Outcome;
import com.jobhuntagent.app.run.AgentRuns;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.run.PhaseWork;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.domain.ActionStatus;
import com.jobhuntagent.domain.AgentRunStatus;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.ApplyMode;
import com.jobhuntagent.domain.Phase;

import org.springframework.stereotype.Component;

/**
 * Phase 1: each portal has a thread that refreshes the profile, looks for jobs and applies
 * where it may, one after the other. A portal that has a problem does not stop the others,
 * and a refresh that did not work does not stop the search.
 */
@Component
class PortalsPhase implements PhaseWork {

	/** Longer than a job takes to be sent: that is never cut off. */
	private static final Duration TO_STOP = Duration.ofSeconds(25);

	private final PortalBrowser browser;

	private final PortalRefreshAgent refreshAgent;

	private final PortalSearch search;

	private final PortalApply apply;

	private final ApplyActions actions;

	private final AgentRunner runner;

	private final AgentRuns runs;

	private final JobHuntSettings settings;

	PortalsPhase(PortalBrowser browser, PortalRefreshAgent refreshAgent, PortalSearch search, PortalApply apply,
			ApplyActions actions, AgentRunner runner, AgentRuns runs, JobHuntSettings settings) {
		this.browser = browser;
		this.refreshAgent = refreshAgent;
		this.search = search;
		this.apply = apply;
		this.actions = actions;
		this.runner = runner;
		this.runs = runs;
		this.settings = settings;
	}

	@Override
	public Phase phase() {
		return Phase.PORTALS;
	}

	@Override
	public Result run(Context context) throws InterruptedException {
		List<PortalSettings> portals = settings.portals()
			.stream()
			.filter(portal -> portal.enabled() && !portal.isLinkedIn())
			.toList();
		actions.settleApplied();
		if (portals.isEmpty()) {
			return visitAll(portals, context);
		}
		// An empty tab that keeps the window open. If Chrome does not open, that is one problem and not one per portal.
		try (PortalTab window = browser.openTab(portals.getFirst().url())) {
			return visitAll(portals, context);
		}
		catch (AgentStoppedException ex) {
			return Result.incomplete("No website was visited. " + ex.getMessage());
		}
	}

	private Result visitAll(List<PortalSettings> portals, Context context) throws InterruptedException {
		Semaphore places = new Semaphore(settings.run().maxParallelPortals());
		List<String> gaps = new CopyOnWriteArrayList<>();
		AtomicInteger done = new AtomicInteger();
		AtomicBoolean stopping = new AtomicBoolean();
		List<Thread> workers = portals.stream()
			.map(portal -> Thread.ofPlatform().name("portal-" + portal.name()).start(() -> {
				try {
					places.acquire();
					try {
						List<String> problems = visit(portal, context.runId(), stopping);
						if (problems.isEmpty()) {
							done.incrementAndGet();
						}
						gaps.addAll(problems.stream().distinct().map(problem -> portal.name() + ": " + problem).toList());
					}
					finally {
						places.release();
					}
				}
				catch (InterruptedException ex) {
					gaps.add(portal.name() + ": The time was up.");
				}
			}))
			.toList();
		try {
			for (Thread worker : workers) {
				worker.join();
			}
		}
		catch (InterruptedException ex) {
			stopping.set(true);
			stop(workers);
			throw ex;
		}
		String message = done + " of " + portals.size() + " websites done.";
		return gaps.isEmpty() ? Result.complete(message) : Result.incomplete(message + " " + String.join(" ", gaps));
	}

	/** Returns the problems, as sentences for the user. */
	private List<String> visit(PortalSettings portal, long runId, AtomicBoolean stopping)
			throws InterruptedException {
		List<String> problems = new CopyOnWriteArrayList<>();
		if (refreshAgent.canRefresh(portal) && !isDone(portal, AgentType.PORTAL_REFRESH, runId)) {
			note(problems, Optional.of(runner.run(portal.name(), AgentType.PORTAL_REFRESH, runId,
					progress -> refreshAgent.refresh(portal, progress))));
		}
		check(stopping);
		if (search.canSearch(portal) && !isDone(portal, AgentType.PORTAL_SEARCH, runId)) {
			note(problems, search.search(portal, runId));
		}
		check(stopping);
		if (apply.canApply(portal)) {
			boolean duringSweep = settings.apply().mode() == ApplyMode.DURING_SWEEP;
			actions.propose(List.of(portal.name()), settings.apply().minMatchScore(),
					duringSweep ? ActionStatus.APPROVED : ActionStatus.PROPOSED, runId);
			apply.apply(portal, runId).ifPresent(outcome -> note(problems, Optional.of(outcome)));
		}
		return problems;
	}

	private static void check(AtomicBoolean stopping) throws InterruptedException {
		if (stopping.get()) {
			throw new InterruptedException();
		}
	}

	/**
	 * Each worker is interrupted once at most: a second time could hit it while it stores how it
	 * ended. Searching and applying know themselves when they can stop.
	 */
	private void stop(List<Thread> workers) throws InterruptedException {
		Set<Thread> interrupted = new HashSet<>();
		Instant giveUp = Instant.now().plus(TO_STOP);
		while (workers.stream().anyMatch(Thread::isAlive) && Instant.now().isBefore(giveUp)) {
			// Again each time, for one that was just starting.
			search.stopAll("The time was up. What I found is saved.");
			apply.stopAll();
			for (Thread worker : workers) {
				if (!search.isWorking(worker) && !apply.isWorking(worker) && interrupted.add(worker)) {
					worker.interrupt();
				}
			}
			Thread.sleep(50);
		}
	}

	private static void note(List<String> problems, Optional<Outcome> outcome) {
		if (outcome.isEmpty()) {
			problems.add("Somebody is already working there.");
		}
		else if (!outcome.get().done()) {
			problems.add(outcome.get().message());
		}
	}

	/** After a restart or a second click, what already worked today is not done again. */
	private boolean isDone(PortalSettings portal, AgentType agent, long runId) {
		return runs.findOfRun(runId)
			.stream()
			.anyMatch(run -> run.portal().equals(portal.name()) && run.agent() == agent && run.status() == AgentRunStatus.DONE);
	}

}
