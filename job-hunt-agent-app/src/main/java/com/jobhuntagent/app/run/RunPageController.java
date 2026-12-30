package com.jobhuntagent.app.run;

import java.net.URI;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** A fixed address for "today's run", for links and the run script. */
@RestController
class RunPageController {

	private final RunQueries queries;

	RunPageController(RunQueries queries) {
		this.queries = queries;
	}

	/** Without an id, the page says that there is no run yet. */
	@GetMapping("/run/today")
	ResponseEntity<Void> today() {
		String page = queries.findToday().map(run -> "/run.html?id=" + run.id()).orElse("/run.html");
		return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(page)).build();
	}

}
