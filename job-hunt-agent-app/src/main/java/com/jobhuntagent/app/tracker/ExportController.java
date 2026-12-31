package com.jobhuntagent.app.tracker;

import com.jobhuntagent.app.tracker.Exporter.NotExportedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Writes the Excel file on a click. The daily run does it as well. */
@RestController
class ExportController {

	record Exported(String file) {
	}

	private static final Logger log = LoggerFactory.getLogger(ExportController.class);

	private final Exporter exporter;

	ExportController(Exporter exporter) {
		this.exporter = exporter;
	}

	@PostMapping("/api/export")
	Exported export() throws NotExportedException {
		return new Exported(exporter.export().toString());
	}

	@ExceptionHandler
	ProblemDetail handle(NotExportedException ex) {
		log.warn("The export was not written", ex);
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
	}

}
