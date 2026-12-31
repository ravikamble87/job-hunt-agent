package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentRuns.AgentRun;
import com.jobhuntagent.app.run.AgentRuns;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.domain.JobDecision;
import com.jobhuntagent.domain.AgentRunStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** For the jobs page. "Today" is the day in India. */
@RestController
@RequestMapping("/api/portals")
class PortalController {

	/** {@code minutesLeft} is a guess; null if nothing is running. Jobs from {@code goodFrom} points are worth applying to. */
	record Today(List<String> portals, List<AgentRun> runs, Integer minutesLeft, int goodFrom, int appliesLeft,
			List<JobView> jobs) {
	}

	private static final Logger log = LoggerFactory.getLogger(PortalController.class);

	private static final int SECONDS_TO_LOAD = 5;

	private final PortalSearch search;

	private final PortalApply apply;

	private final ApplicationClaims claims;

	private final AgentRuns runs;

	private final JobPostings postings;

	private final TrackerCopy trackerCopy;

	private final Clock clock;

	private final int goodFrom;

	PortalController(PortalSearch search, PortalApply apply, ApplicationClaims claims, AgentRuns runs,
			JobPostings postings, TrackerCopy trackerCopy, Clock clock, JobHuntSettings settings) {
		this.trackerCopy = trackerCopy;
		this.apply = apply;
		this.claims = claims;
		this.goodFrom = settings.apply().minMatchScore();
		this.search = search;
		this.runs = runs;
		this.postings = postings;
		this.clock = clock;
	}

	/** Returns at once with the names of the portals it started. */
	@PostMapping("/search")
	@ResponseStatus(HttpStatus.ACCEPTED)
	List<String> search() {
		return search.start();
	}

	/** Applies to the ticked jobs. Returns the names of the portals on which it started. */
	@PostMapping("/apply")
	@ResponseStatus(HttpStatus.ACCEPTED)
	List<String> apply() {
		return apply.start();
	}

	@PostMapping("/stop")
	@ResponseStatus(HttpStatus.ACCEPTED)
	void stop() {
		search.stopAll("You stopped the search.");
		apply.stopAll();
	}

	/** The searches of today, and the jobs seen in the last {@code days} days including today. */
	@GetMapping("/today")
	Today today(@RequestParam(defaultValue = "1") int days) {
		Instant start = BusinessTime.startOfDay(clock.instant());
		List<AgentRun> latest = runs.findLatest(start);
		return new Today(search.searchable().stream().map(PortalSettings::name).toList(), latest, minutesLeft(latest),
				goodFrom, apply.leftToday(), postings.findSeenSince(start.minus(Duration.ofDays(Math.clamp(days, 1, 90) - 1))));
	}

	/** Without {@code decision}, an earlier one is taken back. */
	@PostMapping("/jobs/{id}/decision")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void decide(@PathVariable long id, @RequestParam(required = false) JobDecision decision) {
		if (!postings.decide(id, decision)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
	}

	/** What the user knows about an application: it was sent, or it was not. */
	@PostMapping("/jobs/{id}/applied")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void applied(@PathVariable long id, @RequestParam boolean sent) {
		JobPostings.Origin job = postings.findOrigin(id)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
		claims.settle(id, job.portal(), job.fingerprint(), sent);
	}

	record CopyWritten(String file) {
	}

	/** The app also writes one after each run on a portal. */
	@PostMapping("/tracker-copy")
	CopyWritten writeTrackerCopy() throws TrackerCopy.NotWrittenException {
		return new CopyWritten(trackerCopy.write().toString());
	}

	@ExceptionHandler
	ProblemDetail handle(TrackerCopy.NotWrittenException ex) {
		log.warn("The tracker copy was not written", ex);
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
	}

	private Integer minutesLeft(List<AgentRun> latest) {
		Integer longest = null;
		for (AgentRun run : latest) {
			PortalSettings portal = search.searchable()
				.stream()
				.filter(candidate -> candidate.name().equals(run.portal()))
				.findFirst()
				.orElse(null);
			// Before the lists are read, nobody knows how many pages will follow.
			if (portal == null || run.status() != AgentRunStatus.RUNNING || run.jobsToRead() == 0) {
				continue;
			}
			int secondsPerPage = (portal.minDelaySeconds() + portal.maxDelaySeconds()) / 2 + SECONDS_TO_LOAD;
			int minutes = Math.ceilDiv((run.jobsToRead() - run.jobsRead()) * secondsPerPage, 60);
			longest = (longest == null) ? minutes : Math.max(longest, minutes);
		}
		return longest;
	}

	@GetMapping("/runs/{id}/events")
	List<AgentRuns.Event> events(@PathVariable long id, @RequestParam(defaultValue = "0") long after) {
		return runs.findEvents(id, after);
	}

}
