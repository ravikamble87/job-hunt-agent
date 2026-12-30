package com.jobhuntagent.app.sweep;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.app.sweep.PortalRuns.PortalRun;
import com.jobhuntagent.domain.JobDecision;
import com.jobhuntagent.domain.PortalRunStatus;

import org.springframework.http.HttpStatus;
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
	record Today(List<String> portals, List<PortalRun> runs, Integer minutesLeft, int goodFrom, List<JobView> jobs) {
	}

	private static final int SECONDS_TO_LOAD = 5;

	private final PortalSearch search;

	private final PortalRuns runs;

	private final JobPostings postings;

	private final Clock clock;

	private final int goodFrom;

	PortalController(PortalSearch search, PortalRuns runs, JobPostings postings, Clock clock, JobHuntSettings settings) {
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

	@PostMapping("/stop")
	@ResponseStatus(HttpStatus.ACCEPTED)
	void stop() {
		search.stopAll();
	}

	/** The searches of today, and the jobs seen in the last {@code days} days including today. */
	@GetMapping("/today")
	Today today(@RequestParam(defaultValue = "1") int days) {
		Instant start = BusinessTime.startOfDay(clock.instant());
		List<PortalRun> latest = runs.findLatest(start);
		return new Today(search.searchable().stream().map(PortalSettings::name).toList(), latest, minutesLeft(latest),
				goodFrom, postings.findSeenSince(start.minus(Duration.ofDays(Math.clamp(days, 1, 90) - 1))));
	}

	/** Without {@code decision}, an earlier one is taken back. */
	@PostMapping("/jobs/{id}/decision")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void decide(@PathVariable long id, @RequestParam(required = false) JobDecision decision) {
		if (!postings.decide(id, decision)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}
	}

	private Integer minutesLeft(List<PortalRun> latest) {
		Integer longest = null;
		for (PortalRun run : latest) {
			PortalSettings portal = search.searchable()
				.stream()
				.filter(candidate -> candidate.name().equals(run.portal()))
				.findFirst()
				.orElse(null);
			// Before the lists are read, nobody knows how many pages will follow.
			if (portal == null || run.status() != PortalRunStatus.RUNNING || run.jobsToRead() == 0) {
				continue;
			}
			int secondsPerPage = (portal.minDelaySeconds() + portal.maxDelaySeconds()) / 2 + SECONDS_TO_LOAD;
			int minutes = Math.ceilDiv((run.jobsToRead() - run.jobsRead()) * secondsPerPage, 60);
			longest = (longest == null) ? minutes : Math.max(longest, minutes);
		}
		return longest;
	}

	@GetMapping("/runs/{id}/events")
	List<PortalRuns.Event> events(@PathVariable long id, @RequestParam(defaultValue = "0") long after) {
		return runs.findEvents(id, after);
	}

}
