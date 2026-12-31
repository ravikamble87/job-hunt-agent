package com.jobhuntagent.app.run;

import java.util.Arrays;
import java.util.List;

import com.jobhuntagent.app.run.RunQueries.RunSummary;
import com.jobhuntagent.domain.Phase;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api")
class RunController {

	/** A phase in the words of the dashboard. */
	record PhaseInfo(Phase phase, int number, String title, String explanation) {
	}

	private final DailyRunOrchestrator orchestrator;

	private final RunQueries queries;

	private final AgentRuns agentRuns;

	private final ChangeStreams streams;

	RunController(DailyRunOrchestrator orchestrator, RunQueries queries, AgentRuns agentRuns, ChangeStreams streams) {
		this.orchestrator = orchestrator;
		this.queries = queries;
		this.agentRuns = agentRuns;
		this.streams = streams;
	}

	/** 201 when this call created the run, 200 when it resumed today's run or left it alone. */
	@PostMapping("/runs/trigger")
	ResponseEntity<RunTriggerResult> trigger(@RequestParam(defaultValue = "MANUAL") TriggerType type) {
		RunTriggerResult result = orchestrator.trigger(type);
		boolean created = result.started() && !result.resumed();
		return ResponseEntity.status(created ? HttpStatus.CREATED : HttpStatus.OK).body(result);
	}

	@PostMapping("/runs/stop")
	@ResponseStatus(HttpStatus.ACCEPTED)
	void stop() {
		orchestrator.stopNow();
	}

	/** 404 when no run was started today. */
	@GetMapping("/runs/today")
	ResponseEntity<RunView> today() {
		return ResponseEntity.of(queries.findToday());
	}

	@GetMapping("/runs/{id}")
	ResponseEntity<RunView> run(@PathVariable long id) {
		return ResponseEntity.of(queries.find(id));
	}

	@GetMapping("/runs")
	List<RunSummary> runs() {
		return queries.findLatest(60);
	}

	@GetMapping("/phases")
	List<PhaseInfo> phases() {
		return Arrays.stream(Phase.values())
			.map(phase -> new PhaseInfo(phase, phase.number(), phase.title(), phase.explanation()))
			.toList();
	}

	/** The journal of one agent, after the event with the number {@code after}. */
	@GetMapping("/agent-runs/{id}/events")
	List<AgentRuns.Event> events(@PathVariable long id, @RequestParam(defaultValue = "0") long after) {
		return agentRuns.findEvents(id, after);
	}

	/** Stays open, and says "changed" whenever a page should read its data again. */
	@GetMapping(path = "/changes", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	SseEmitter changes() {
		return streams.open();
	}

}
