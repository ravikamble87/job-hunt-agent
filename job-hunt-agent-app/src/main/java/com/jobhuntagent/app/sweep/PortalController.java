package com.jobhuntagent.app.sweep;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.app.sweep.PortalRuns.PortalRun;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** For the jobs page. "Today" is the day in India. */
@RestController
@RequestMapping("/api/portals")
class PortalController {

	record Today(List<String> portals, List<PortalRun> runs, List<JobView> jobs) {
	}

	private final PortalSearch search;

	private final PortalRuns runs;

	private final JobPostings postings;

	private final Clock clock;

	PortalController(PortalSearch search, PortalRuns runs, JobPostings postings, Clock clock) {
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

	@GetMapping("/today")
	Today today() {
		Instant start = BusinessTime.startOfDay(clock.instant());
		return new Today(search.searchable().stream().map(PortalSettings::name).toList(), runs.findLatest(start),
				postings.findSeenSince(start));
	}

	@GetMapping("/runs/{id}/events")
	List<PortalRuns.Event> events(@PathVariable long id, @RequestParam(defaultValue = "0") long after) {
		return runs.findEvents(id, after);
	}

}
