package com.jobhuntagent.app.sweep;

import java.time.Clock;
import java.util.Locale;
import java.util.Set;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.sweep.JobFileWriter.Format;
import jakarta.validation.constraints.Size;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Gives a list of jobs as a file. */
@RestController
class JobExportController {

	private final JobPostings postings;

	private final JobFileWriter writer;

	private final Clock clock;

	JobExportController(JobPostings postings, JobFileWriter writer, Clock clock) {
		this.postings = postings;
		this.writer = writer;
		this.clock = clock;
	}

	/** The page sends the ids of the jobs it shows, so the file cannot differ from what the user sees. */
	@GetMapping("/api/portals/jobs/export")
	ResponseEntity<byte[]> export(@RequestParam @Size(min = 1, max = 500) Set<Long> ids, @RequestParam Format format,
			@RequestParam(defaultValue = "true") boolean safeToShare) {
		String name = "jobs-" + BusinessTime.dateOf(clock.instant()) + (safeToShare ? "" : "-private") + "."
				+ format.name().toLowerCase(Locale.ROOT);
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(format.mediaType()))
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
			.body(writer.write(postings.findForExport(ids), format, safeToShare));
	}

}
