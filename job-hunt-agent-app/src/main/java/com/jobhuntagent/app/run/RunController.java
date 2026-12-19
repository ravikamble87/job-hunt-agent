package com.jobhuntagent.app.run;

import com.jobhuntagent.domain.RunMode;
import com.jobhuntagent.domain.RunTriggerResult;
import com.jobhuntagent.domain.TriggerType;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/runs")
class RunController {

	private final DailyRunOrchestrator orchestrator;

	RunController(DailyRunOrchestrator orchestrator) {
		this.orchestrator = orchestrator;
	}

	/** 201 when this call created the run, 200 when it resumed today's run or left it alone. */
	@PostMapping("/trigger")
	ResponseEntity<RunTriggerResult> trigger(@RequestParam(defaultValue = "MANUAL") TriggerType type,
			@RequestParam(defaultValue = "FULL") RunMode mode) {
		RunTriggerResult result = orchestrator.trigger(type, mode);
		boolean created = result.started() && !result.resumed();
		return ResponseEntity.status(created ? HttpStatus.CREATED : HttpStatus.OK).body(result);
	}

}
