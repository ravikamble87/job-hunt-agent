package com.jobhuntagent.app.sweep;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.PortalSettings;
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

	/** Waits between two pages like a person would, out of respect for the portal. */
	interface Pause {

		void between(int minSeconds, int maxSeconds) throws InterruptedException;

	}

	private record Candidate(long id, FoundJob job, int points) {
	}

	private final Map<String, PortalAgent> agents;

	private final PortalBrowser browser;

	private final PortalRuns runs;

	private final JobPostings postings;

	private final RuleJobScorer firstScorer;

	private final JobScorer scorer;

	private final List<PortalSettings> portals;

	private final Pause pause;

	private final Semaphore places;

	private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

	@Autowired
	PortalSearch(List<PortalAgent> agents, PortalBrowser browser, PortalRuns runs, JobPostings postings,
			RuleJobScorer firstScorer, JobScorer scorer, JobHuntSettings settings) {
		this(agents, browser, runs, postings, firstScorer, scorer, settings.portals(), settings.run().maxParallelPortals(),
				(min, max) -> Thread.sleep(ThreadLocalRandom.current().nextLong(min * 1000L, max * 1000L + 1)));
	}

	PortalSearch(List<PortalAgent> agents, PortalBrowser browser, PortalRuns runs, JobPostings postings,
			RuleJobScorer firstScorer, JobScorer scorer, List<PortalSettings> portals, int maxParallel, Pause pause) {
		this.agents = agents.stream().collect(Collectors.toMap(PortalAgent::portal, Function.identity()));
		this.browser = browser;
		this.runs = runs;
		this.postings = postings;
		this.firstScorer = firstScorer;
		this.scorer = scorer;
		this.portals = portals;
		this.places = new Semaphore(maxParallel);
		this.pause = pause;
	}

	/** Starts every portal that can be searched and is not being searched already. Returns their names. */
	List<String> start() {
		List<String> started = new ArrayList<>();
		for (PortalSettings portal : searchable()) {
			runs.start(portal.name()).ifPresent(runId -> {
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

	private void run(PortalSettings portal, long runId) {
		RunEvents events = runs.events(runId);
		try {
			places.acquire();
			try (PortalTab tab = browser.openTab(portal.url())) {
				events.say(search(portal, agents.get(portal.name()), tab, runId, events));
				// No message: the page shows the numbers.
				runs.finish(runId, PortalRunStatus.DONE, null);
			}
			finally {
				places.release();
			}
		}
		catch (PortalStoppedException ex) {
			end(runId, PortalRunStatus.STOPPED, ex.getMessage());
		}
		catch (InterruptedException ex) {
			end(runId, PortalRunStatus.FAILED, "The app was closed during the search.");
		}
		catch (RuntimeException ex) {
			log.error("The search on {} failed", portal.name(), ex);
			end(runId, PortalRunStatus.FAILED, "Something went wrong. The log file of the app has the details.");
		}
	}

	private void end(long runId, PortalRunStatus status, String message) {
		try {
			runs.problem(runId, message);
			runs.finish(runId, status, message);
		}
		catch (RuntimeException ex) {
			log.warn("The end of portal run {} was not stored; it is closed at the next start", runId, ex);
		}
	}

	private String search(PortalSettings portal, PortalAgent agent, PortalTab tab, long runId, RunEvents events)
			throws PortalStoppedException, InterruptedException {
		Map<String, FoundJob> found = new LinkedHashMap<>();
		for (String query : portal.searchQueries()) {
			if (!found.isEmpty()) {
				pause.between(portal.minDelaySeconds(), portal.maxDelaySeconds());
			}
			List<FoundJob> jobs = agent.search(tab, portal.url(), query);
			jobs.forEach(job -> found.putIfAbsent(job.externalId(), job));
			events.say("I searched for \"" + query + "\" and saw " + jobs.size() + " jobs.");
		}
		List<Candidate> candidates = store(found, runId, events);
		List<Candidate> best = candidates.stream()
			.filter(candidate -> candidate.points() >= WORTH_READING)
			.sorted(Comparator.comparingInt(Candidate::points).reversed())
			.limit(portal.maxJobsRead())
			.toList();
		events.say("I will open the " + best.size() + " that look best, slowly, one after the other.");
		int unreadable = 0;
		for (Candidate candidate : best) {
			pause.between(portal.minDelaySeconds(), portal.maxDelaySeconds());
			if (!read(candidate, agent, tab, runId, events) && ++unreadable == MOST_UNREADABLE) {
				throw new PortalStoppedException("Several job pages look different than expected.");
			}
		}
		return "Done: " + found.size() + " jobs seen, " + (best.size() - unreadable) + " read.";
	}

	/** Returns the jobs whose own page was not read yet. */
	private List<Candidate> store(Map<String, FoundJob> found, long runId, RunEvents events) throws InterruptedException {
		List<Candidate> unread = new ArrayList<>();
		int isNew = 0;
		for (FoundJob job : found.values()) {
			JobPostings.Saved saved = postings.save(job);
			isNew += saved.isNew() ? 1 : 0;
			if (!saved.read()) {
				JobScore score = firstScorer.score(job, events);
				postings.saveScore(saved.id(), score);
				unread.add(new Candidate(saved.id(), job, score.points()));
			}
		}
		runs.count(runId, found.size(), isNew, 0);
		events.say(isNew + " of the " + found.size() + " jobs are new.");
		return unread;
	}

	private boolean read(Candidate candidate, PortalAgent agent, PortalTab tab, long runId, RunEvents events)
			throws PortalStoppedException, InterruptedException {
		FoundJob job = candidate.job();
		Optional<JobDetails> details = agent.read(tab, job);
		if (details.isEmpty()) {
			events.detail("I could not read the page of \"" + job.title() + "\".", Map.of("url", job.url()));
			return false;
		}
		JobScore score = scorer.score(job.with(details.get()), events);
		postings.saveDetails(candidate.id(), details.get());
		postings.saveScore(candidate.id(), score);
		runs.count(runId, 0, 0, 1);
		events.detail(score.points() + " of 10: " + job.title() + " at " + job.company(),
				Map.of("reasons", score.reasons(), "url", job.url()));
		return true;
	}

}
