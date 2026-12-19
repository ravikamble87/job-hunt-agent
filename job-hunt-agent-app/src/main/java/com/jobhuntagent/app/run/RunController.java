package com.jobhuntagent.app.run;

import java.util.List;

import com.jobhuntagent.domain.RunMode;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/runs")
class RunController {

	private final DailyRunOrchestrator orchestrator;

	private final RunQueries queries;

	RunController(DailyRunOrchestrator orchestrator, RunQueries queries) {
		this.orchestrator = orchestrator;
		this.queries = queries;
	}

	/** 201 when this call created the run, 200 when it resumed today's run or left it alone. */
	@PostMapping("/trigger")
	ResponseEntity<RunTriggerResult> trigger(@RequestParam(defaultValue = "MANUAL") TriggerType type,
			@RequestParam(defaultValue = "FULL") RunMode mode) {
		RunTriggerResult result = orchestrator.trigger(type, mode);
		boolean created = result.started() && !result.resumed();
		return ResponseEntity.status(created ? HttpStatus.CREATED : HttpStatus.OK).body(result);
	}

	/** 404 when no run was started today. */
	@GetMapping("/today")
	ResponseEntity<RunView> today() {
		return ResponseEntity.of(queries.findToday());
	}

	/** The steps started so far, in order; 404 when the run does not exist. */
	@GetMapping("/{id}/steps")
	ResponseEntity<List<StepView>> steps(@PathVariable long id) {
		return ResponseEntity.of(queries.findSteps(id));
	}

}
