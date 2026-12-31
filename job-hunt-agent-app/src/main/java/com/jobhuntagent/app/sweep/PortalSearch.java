package com.jobhuntagent.app.sweep;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.domain.PortalRunPurpose;
import com.jobhuntagent.domain.PortalRunStatus;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Looks for jobs on the portals, several portals at once but one page at a time on each. It
 * only reads: nothing here can apply to a job.
 */
@Service
class PortalSearch {

	private static final Logger log = LoggerFactory.getLogger(PortalSearch.class);

	/** What the list of results has to promise before the page of a job is opened. */
	private static final int WORTH_READING = 4;

	private static final int MOST_UNREADABLE = 3;

	private static final int MOST_PER_COMPANY = 2;

	/** Waits between two pages like a person would, out of respect for the portal. */
	interface Pause {

		void sleep(Duration length) throws InterruptedException;

	}

	private record Candidate(long id, FoundJob job, int points) {
	}

	private final Map<String, PortalAgent> agents;

	private final PortalBrowser browser;

	private final PortalRuns runs;

	private final JobPostings postings;

	private final RuleJobScorer firstScorer;

	private final JobScorer scorer;

	private final TrackerCopy trackerCopy;

	private final List<PortalSettings> portals;

	private final Clock clock;

	private final Pause pause;

	private final Semaphore places;

	/** The threads of the searches that are going on, by the id of their run. */
	private final Map<Long, Thread> running = new ConcurrentHashMap<>();

	private final Set<Long> stoppedByUser = ConcurrentHashMap.newKeySet();

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	@Autowired
	PortalSearch(List<PortalAgent> agents, PortalBrowser browser, PortalRuns runs, JobPostings postings,
			RuleJobScorer firstScorer, JobScorer scorer, TrackerCopy trackerCopy, JobHuntSettings settings,
			Clock clock) {
		this(agents, browser, runs, postings, firstScorer, scorer, trackerCopy, settings.portals(),
				settings.run().maxParallelPortals(), clock, Thread::sleep);
	}

	PortalSearch(List<PortalAgent> agents, PortalBrowser browser, PortalRuns runs, JobPostings postings,
			RuleJobScorer firstScorer, JobScorer scorer, TrackerCopy trackerCopy, List<PortalSettings> portals,
			int maxParallel, Clock clock, Pause pause) {
		this.agents = agents.stream().collect(Collectors.toMap(PortalAgent::portal, Function.identity()));
		this.browser = browser;
		this.runs = runs;
		this.postings = postings;
		this.firstScorer = firstScorer;
		this.scorer = scorer;
		this.trackerCopy = trackerCopy;
		this.portals = portals;
		this.places = new Semaphore(maxParallel);
		this.clock = clock;
		this.pause = pause;
	}

	/** Starts every portal that can be searched and is not being searched already. Returns their names. */
	List<String> start() {
		List<String> started = new ArrayList<>();
		for (PortalSettings portal : searchable()) {
			runs.start(portal.name(), PortalRunPurpose.SEARCH).ifPresent(runId -> {
				started.add(portal.name());
				executor.execute(() -> run(portal, runId));
			});
		}
		return started;
	}

	/** Switched on in the settings, and the app knows its pages. */
	List<PortalSettings> searchable() {
		return portals.stream().filter(portal -> portal.enabled() && agents.containsKey(portal.name())).toList();
	}

	@PreDestroy
	void stop() {
		executor.shutdownNow();
	}

	/** Ends all searches as soon as possible. What was read so far stays. */
	void stopAll() {
		for (Long runId : running.keySet()) {
			// Atomic with the removal in run(), so that nothing is interrupted after its search has ended.
			running.computeIfPresent(runId, (id, thread) -> {
				stoppedByUser.add(id);
				thread.interrupt();
				return thread;
			});
		}
	}

	private void run(PortalSettings portal, long runId) {
		running.put(runId, Thread.currentThread());
		PortalRunStatus status;
		String message;
		try {
			runs.activity(runId, "Waiting for another website to finish.", null);
			places.acquire();
			try (PortalTab tab = browser.openTab(portal.url())) {
				new Search(portal, agents.get(portal.name()), tab, runId, runs.events(runId)).run();
				status = PortalRunStatus.DONE;
				// The page shows the numbers.
				message = null;
			}
			finally {
				places.release();
			}
		}
		catch (PortalStoppedException ex) {
			status = PortalRunStatus.STOPPED;
			message = ex.getMessage();
		}
		catch (InterruptedException ex) {
			status = PortalRunStatus.FAILED;
			message = "The app was closed during the search.";
		}
		catch (RuntimeException ex) {
			log.error("The search on {} failed", portal.name(), ex);
			status = PortalRunStatus.FAILED;
			message = "Something went wrong. The log file of the app has the details.";
		}
		running.remove(runId);
		// Otherwise the interrupt would break the database connection used next.
		Thread.interrupted();
		// An interrupt can show up as any kind of error.
		if (stoppedByUser.remove(runId) && status != PortalRunStatus.DONE) {
			status = PortalRunStatus.STOPPED;
			message = "You stopped the search.";
		}
		// Not after a failure: the app may be closing.
		if (status != PortalRunStatus.FAILED) {
			trackerCopy.writeAfterRun(runs.events(runId));
		}
		end(runId, status, message);
	}

	private void end(long runId, PortalRunStatus status, String message) {
		try {
			if (message != null) {
				runs.problem(runId, message);
			}
			runs.finish(runId, status, message);
		}
		catch (RuntimeException ex) {
			log.warn("The end of portal run {} was not stored; it is closed at the next start", runId, ex);
		}
	}

	/** One search on one portal. */
	private class Search {

		private final PortalSettings portal;

		private final PortalAgent agent;

		private final PortalTab tab;

		private final long runId;

		private final RunEvents events;

		private int unreadable;

		Search(PortalSettings portal, PortalAgent agent, PortalTab tab, long runId, RunEvents events) {
			this.portal = portal;
			this.agent = agent;
			this.tab = tab;
			this.runId = runId;
			this.events = events;
		}

		void run() throws PortalStoppedException, InterruptedException {
			Map<String, FoundJob> found = new LinkedHashMap<>();
			for (String query : portal.searchQueries()) {
				if (!found.isEmpty()) {
					rest();
				}
				runs.activity(runId, "Searching for \"" + query + "\".", null);
				List<FoundJob> jobs = agent.search(tab, portal.url(), query);
				jobs.forEach(job -> found.putIfAbsent(job.externalId(), job));
				events.say("I searched for \"" + query + "\" and saw " + jobs.size() + " jobs.");
			}
			List<Candidate> best = store(found);
			runs.planToRead(runId, best.size());
			events.say("I will open the " + best.size() + " that look best, slowly, one after the other.");
			readAll(best);
			events.say("Done: " + found.size() + " jobs seen, " + (best.size() - unreadable) + " read.");
		}

		/** The model gets a thread of its own, so that it thinks during the pauses between two pages. */
		private void readAll(List<Candidate> best) throws PortalStoppedException, InterruptedException {
			try (ExecutorService scoring = Executors.newSingleThreadExecutor(Thread.ofVirtual().factory())) {
				List<Future<?>> scores = new ArrayList<>();
				try {
					for (Candidate candidate : best) {
						rest();
						Optional<FoundJob> job = read(candidate);
						job.ifPresent(full -> scores.add(scoring.submit(() -> score(candidate.id(), full))));
					}
					runs.activity(runId, "Waiting for the last points from the AI.", null);
					for (Future<?> score : scores) {
						score.get();
					}
				}
				catch (InterruptedException ex) {
					// Without this, closing would wait for the model.
					scoring.shutdownNow();
					throw ex;
				}
				catch (ExecutionException ex) {
					throw new IllegalStateException(ex.getCause());
				}
			}
		}

		private void rest() throws InterruptedException {
			Duration length = Duration.ofMillis(ThreadLocalRandom.current()
				.nextLong(portal.minDelaySeconds() * 1000L, portal.maxDelaySeconds() * 1000L + 1));
			runs.activity(runId, "Waiting before the next page, so that the website is not rushed.",
					clock.instant().plus(length));
			pause.sleep(length);
		}

		/** Returns the jobs whose pages are to be opened. */
		private List<Candidate> store(Map<String, FoundJob> found) throws InterruptedException {
			List<Candidate> unread = new ArrayList<>();
			Map<String, Integer> readPerCompany = new HashMap<>();
			int isNew = 0;
			for (FoundJob job : found.values()) {
				JobPostings.Saved saved = postings.save(job);
				isNew += saved.isNew() ? 1 : 0;
				if (saved.read()) {
					readPerCompany.merge(JobFingerprint.company(job.company()), 1, Integer::sum);
				}
				else {
					JobScore score = firstScorer.score(job, events);
					postings.saveScore(saved.id(), score);
					unread.add(new Candidate(saved.id(), job, score.points()));
				}
			}
			runs.count(runId, found.size(), isNew, 0);
			events.say(isNew + " of the " + found.size() + " jobs are new.");
			// Large companies post the same job many times; the best of them are enough.
			return unread.stream()
				.filter(candidate -> candidate.points() >= WORTH_READING)
				.sorted(Comparator.comparingInt(Candidate::points).reversed())
				.filter(candidate -> readPerCompany.merge(JobFingerprint.company(candidate.job().company()), 1,
						Integer::sum) <= MOST_PER_COMPANY)
				.limit(portal.maxJobsRead())
				.toList();
		}

		/** Empty if there is no job on the page. The rules score it at once; the model may follow. */
		private Optional<FoundJob> read(Candidate candidate) throws PortalStoppedException, InterruptedException {
			FoundJob job = candidate.job();
			runs.activity(runId, "Reading \"" + job.title() + "\".", null);
			Optional<JobDetails> details = agent.read(tab, job);
			if (details.isEmpty()) {
				events.detail("I could not read the page of \"" + job.title() + "\".", Map.of("url", job.url()));
				if (++unreadable == MOST_UNREADABLE) {
					throw new PortalStoppedException("Several job pages look different than expected.");
				}
				return Optional.empty();
			}
			FoundJob full = job.with(details.get());
			postings.saveScore(candidate.id(), firstScorer.score(full, events));
			postings.saveDetails(candidate.id(), details.get());
			runs.count(runId, 0, 0, 1);
			return Optional.of(full);
		}

		private Void score(long id, FoundJob job) throws InterruptedException {
			JobScore score = scorer.score(job, events);
			postings.saveScore(id, score);
			events.detail(score.points() + " of 10: " + job.title() + " at " + job.company(),
					Map.of("reasons", score.reasons(), "url", job.url()));
			return null;
		}

	}

}
