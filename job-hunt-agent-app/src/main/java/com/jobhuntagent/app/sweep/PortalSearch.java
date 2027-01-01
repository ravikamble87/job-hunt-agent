package com.jobhuntagent.app.sweep;

import tools.jackson.databind.json.JsonMapper;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.AgentRuns;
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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.regex.Pattern;

import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.JobSource;
import com.jobhuntagent.domain.AgentRunStatus;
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

	private static final Pattern SOFTWARE = Pattern.compile(
			"\\b(technical|tech|software|platform|back-?end|full[- ]?stack|engineering|solutions? architect)\\b", Pattern.CASE_INSENSITIVE);

	private static final int MOST_UNREADABLE = 3;

	private static final int MOST_PER_COMPANY = 2;

	/** Waits between two pages like a person would, out of respect for the portal. */
	interface Pause {

		void sleep(Duration length) throws InterruptedException;

	}

	/** A search ends when it has found this many jobs with at least this score. */
	record Goal(int minScore, int jobs) {
	}

	private record Candidate(long id, FoundJob job, int points) {
	}

	private final Map<String, PortalJobSearchAgent> agents;

	private final PortalBrowser browser;

	private final AgentRuns runs;

	private final JobPostings postings;

	private final RuleJobScorer firstScorer;

	private final JobMatchScorer scorer;

	private final List<PortalSettings> portals;

	private final Goal goal;

	private final Clock clock;

	private final Pause pause;

	private final Semaphore places;

	/** The threads of the searches that are going on, by the id of their run. */
	private final Map<Long, Thread> running = new ConcurrentHashMap<>();

	/** Threads of others that are lent to a search, until its end is stored. */
	private final Set<Thread> busy = ConcurrentHashMap.newKeySet();

	/** The runs that were told to stop, and why. */
	private final Map<Long, String> stopped = new ConcurrentHashMap<>();

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	@Autowired
	PortalSearch(List<PortalJobSearchAgent> agents, PortalBrowser browser, AgentRuns runs, JobPostings postings,
			RuleJobScorer firstScorer, JobMatchScorer scorer, JobHuntSettings settings,
			Clock clock, JsonMapper jsonMapper) {
		this(GeneralJobSearchAgent.withGeneral(agents, settings.portals(), jsonMapper), browser, runs, postings, firstScorer, scorer, settings.portals(),
				settings.run().maxParallelPortals(),
				new Goal(settings.apply().minMatchScore(), settings.apply().maxJobsPerPortalPerRun()), clock, Thread::sleep);
	}

	PortalSearch(List<PortalJobSearchAgent> agents, PortalBrowser browser, AgentRuns runs, JobPostings postings,
			RuleJobScorer firstScorer, JobMatchScorer scorer, List<PortalSettings> portals,
			int maxParallel, Goal goal, Clock clock, Pause pause) {
		this.goal = goal;
		this.agents = agents.stream().collect(Collectors.toMap(PortalJobSearchAgent::portal, Function.identity()));
		this.browser = browser;
		this.runs = runs;
		this.postings = postings;
		this.firstScorer = firstScorer;
		this.scorer = scorer;
		this.portals = portals;
		this.places = new Semaphore(maxParallel);
		this.clock = clock;
		this.pause = pause;
	}

	/** Starts every portal that can be searched and is not being searched already. Returns their names. */
	List<String> start() {
		List<String> started = new ArrayList<>();
		for (PortalSettings portal : searchable()) {
			runs.start(portal.name(), AgentType.PORTAL_SEARCH, null).ifPresent(runId -> {
				started.add(portal.name());
				executor.execute(() -> run(portal, runId, null));
			});
		}
		return started;
	}

	/**
	 * Searches one portal in the thread of the caller, for the daily run. Returns how it ended;
	 * empty if somebody is already working there.
	 */
	Optional<AgentRunner.Outcome> search(PortalSettings portal, long dailyRunId) {
		return runs.start(portal.name(), AgentType.PORTAL_SEARCH, dailyRunId).map(runId -> {
			busy.add(Thread.currentThread());
			try {
				return run(portal, runId, dailyRunId);
			}
			finally {
				busy.remove(Thread.currentThread());
			}
		});
	}

	/** Switched on in the settings, and the app knows its pages. */
	List<PortalSettings> searchable() {
		return portals.stream().filter(this::canSearch).toList();
	}

	boolean canSearch(PortalSettings portal) {
		return portal.enabled() && !portal.isLinkedIn() && agents.containsKey(portal.name());
	}

	@PreDestroy
	void stop() {
		executor.shutdownNow();
	}

	/** Ends all searches as soon as possible. What was read so far stays. The reason is for the user. */
	void stopAll(String reason) {
		for (Long runId : running.keySet()) {
			// Atomic with the removal in run(), so that nothing is interrupted after its search has ended.
			running.computeIfPresent(runId, (id, thread) -> {
				if (stopped.putIfAbsent(id, reason) == null) {
					thread.interrupt();
				}
				return thread;
			});
		}
	}

	boolean isWorking(Thread thread) {
		return busy.contains(thread);
	}

	private AgentRunner.Outcome run(PortalSettings portal, long runId, Long dailyRunId) {
		running.put(runId, Thread.currentThread());
		AgentRunStatus status;
		String message;
		try {
			runs.activity(runId, "Waiting for another website to finish.", null);
			places.acquire();
			try (PortalTab tab = browser.openTab(portal.url())) {
				new Search(portal, agents.get(portal.name()), tab, runId, dailyRunId, runs.events(runId)).run();
				status = AgentRunStatus.DONE;
				// The page shows the numbers.
				message = null;
			}
			finally {
				places.release();
			}
		}
		catch (AgentStoppedException ex) {
			status = AgentRunStatus.STOPPED;
			message = ex.getMessage();
		}
		catch (InterruptedException ex) {
			status = AgentRunStatus.FAILED;
			message = "The app was closed during the search.";
		}
		catch (RuntimeException ex) {
			log.error("The search on {} failed", portal.name(), ex);
			status = AgentRunStatus.FAILED;
			message = "Something went wrong. The log file of the app has the details.";
		}
		running.remove(runId);
		// Otherwise the interrupt would break the database connection used next.
		Thread.interrupted();
		// An interrupt can show up as any kind of error.
		String reason = stopped.remove(runId);
		if (reason != null && status != AgentRunStatus.DONE) {
			status = AgentRunStatus.STOPPED;
			message = reason;
		}
		end(runId, status, message);
		return new AgentRunner.Outcome(status, message);
	}

	private void end(long runId, AgentRunStatus status, String message) {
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

		private final PortalJobSearchAgent agent;

		private final PortalTab tab;

		private final long runId;

		private final Long dailyRunId;

		private final RunEvents events;

		private int unreadable;

		/** Counted by the thread of the model. */
		private final AtomicInteger good = new AtomicInteger();

		private int pagesRead;

		Search(PortalSettings portal, PortalJobSearchAgent agent, PortalTab tab, long runId, Long dailyRunId,
				RunEvents events) {
			this.dailyRunId = dailyRunId;
			this.portal = portal;
			this.agent = agent;
			this.tab = tab;
			this.runId = runId;
			this.events = events;
		}

		void run() throws AgentStoppedException, InterruptedException {
			Map<String, FoundJob> found = new LinkedHashMap<>();
			for (String query : portal.searchQueries()) {
				if (!found.isEmpty()) {
					rest();
				}
				runs.activity(runId, "Searching for \"" + query + "\".", null);
				List<FoundJob> jobs;
				try {
					jobs = agent.search(tab, portal.url(), query);
				}
				catch (AgentStoppedException ex) {
					if (found.isEmpty()) {
						throw ex;
					}
					// The site said stop, so no page is opened. The next search reads the best of these.
					store(found);
					throw new AgentStoppedException(ex.getMessage() + " I kept the " + found.size() + " jobs that I had seen before.");
				}
				jobs.forEach(job -> found.putIfAbsent(job.externalId(), job));
				events.say("I searched for \"" + query + "\" and saw " + jobs.size() + " jobs.");
			}
			List<Candidate> best = store(found);
			runs.planToRead(runId, best.size());
			events.say("I will open the " + best.size() + " that look best, slowly, one after the other.");
			readAll(best);
			events.say("Done: " + found.size() + " jobs seen, " + pagesRead + " read, " + good + " of them good.");
		}

		/** The model gets a thread of its own, so that it thinks during the pauses between two pages. */
		private void readAll(List<Candidate> best) throws AgentStoppedException, InterruptedException {
			try (ExecutorService scoring = Executors.newSingleThreadExecutor(Thread.ofVirtual().factory())) {
				List<Future<?>> scores = new ArrayList<>();
				try {
					for (Candidate candidate : best) {
						// Jobs whose points are not known yet may complete the goal, so these are waited for.
						if (good.get() + scores.stream().filter(score -> !score.isDone()).count() >= goal.jobs()) {
							for (Future<?> score : scores) {
								score.get();
							}
						}
						if (good.get() >= goal.jobs()) {
							events.say("I have " + good + " good jobs. That is enough for today.");
							break;
						}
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
				JobPostings.Saved saved = postings.save(job, JobSource.PORTAL, dailyRunId);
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
				.filter(candidate -> candidate.points() >= WORTH_READING || promising(candidate))
				.sorted(Comparator.comparingInt(Candidate::points).reversed())
				.filter(candidate -> candidate.job().company().equals(FoundJob.UNKNOWN_COMPANY) || readPerCompany.merge(JobFingerprint.company(candidate.job().company()), 1,
						Integer::sum) <= MOST_PER_COMPANY)
				.limit(portal.maxJobsRead())
				.toList();
		}

		/** Some lists show only titles. "Technical Lead" may be a Java job, and only its page can tell. */
		private static boolean promising(Candidate candidate) {
			return candidate.points() == WORTH_READING - 1
					&& (candidate.job().description() == null || candidate.job().description().isBlank())
					&& SOFTWARE.matcher(candidate.job().title()).find();
		}

		/** Empty if there is no job on the page. The rules score it at once; the model may follow. */
		private Optional<FoundJob> read(Candidate candidate) throws AgentStoppedException, InterruptedException {
			FoundJob job = candidate.job();
			runs.activity(runId, "Reading \"" + job.title() + "\".", null);
			Optional<JobDetails> details = agent.read(tab, job);
			if (details.isEmpty()) {
				events.detail("I could not read the page of \"" + job.title() + "\".", Map.of("url", job.url()));
				if (++unreadable == MOST_UNREADABLE) {
					throw new AgentStoppedException("Several job pages look different than expected.");
				}
				return Optional.empty();
			}
			FoundJob full = job.with(details.get());
			if (!full.fingerprint().equals(job.fingerprint())) {
				postings.save(full, JobSource.PORTAL, dailyRunId);
			}
			postings.saveScore(candidate.id(), firstScorer.score(full, events));
			postings.saveDetails(candidate.id(), details.get());
			runs.count(runId, 0, 0, 1);
			pagesRead++;
			return Optional.of(full);
		}

		private Void score(long id, FoundJob job) throws InterruptedException {
			JobScore score = scorer.score(job, events);
			postings.saveScore(id, score);
			if (score.points() >= goal.minScore()) {
				good.incrementAndGet();
			}
			events.detail(score.points() + " of 10: " + job.title() + " at " + job.company(),
					Map.of("reasons", score.reasons(), "url", job.url()));
			return null;
		}

	}

}
