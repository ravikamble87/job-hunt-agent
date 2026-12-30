package com.jobhuntagent.app.run;

import java.util.Arrays;
import java.util.List;

import com.jobhuntagent.domain.DailyStep;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** What the run viewer reads. */
@RestController
@RequestMapping("/api")
class RunEventController {

	/** A step in the words of the viewer. */
	record StepInfo(int stepNo, String name, String explanation) {
	}

	private final RunQueries queries;

	private final RunEventStreams streams;

	RunEventController(RunQueries queries, RunEventStreams streams) {
		this.queries = queries;
		this.streams = streams;
	}

	@GetMapping("/steps")
	List<StepInfo> steps() {
		return Arrays.stream(DailyStep.values())
			.map(step -> new StepInfo(step.number(), step.friendlyName(), step.explanation()))
			.toList();
	}

	/** The events with a higher number than {@code after}; 404 when the run does not exist. */
	@GetMapping("/runs/{id}/events")
	ResponseEntity<List<RunEventView>> events(@PathVariable long id, @RequestParam(defaultValue = "0") int after) {
		return ResponseEntity.of(queries.findEvents(id, after));
	}

	/**
	 * The same events as a stream that stays open for new ones. A browser that reconnects sends
	 * the number of the last event it got in a header, which is newer than the one in the URL.
	 */
	@GetMapping(path = "/runs/{id}/events/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	ResponseEntity<SseEmitter> stream(@PathVariable long id, @RequestParam(defaultValue = "0") int after,
			@RequestHeader(name = "Last-Event-ID", required = false) Integer lastEventId) {
		if (!queries.exists(id)) {
			return ResponseEntity.notFound().build();
		}
		return ResponseEntity.ok(streams.open(id, lastEventId == null ? after : lastEventId));
	}

}
