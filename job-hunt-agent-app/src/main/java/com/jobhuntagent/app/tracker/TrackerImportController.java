package com.jobhuntagent.app.tracker;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/import")
class TrackerImportController {

	private final TrackerImportService importService;

	TrackerImportController(TrackerImportService importService) {
		this.importService = importService;
	}

	/** Only reports, unless the caller asks for a real import with {@code dryRun=false}. */
	@PostMapping("/tracker")
	ImportReport importTracker(@RequestParam(defaultValue = "true") boolean dryRun) {
		return importService.importTracker(dryRun);
	}

	@ExceptionHandler
	ProblemDetail handle(TrackerFileException ex) {
		HttpStatus status = switch (ex.reason()) {
			case MISSING -> HttpStatus.NOT_FOUND;
			case LOCKED -> HttpStatus.LOCKED;
			case INVALID -> HttpStatus.UNPROCESSABLE_CONTENT;
		};
		return ProblemDetail.forStatusAndDetail(status, ex.getMessage());
	}

}
