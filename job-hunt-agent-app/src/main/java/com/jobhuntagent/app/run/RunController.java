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

	private final RunTrigger runTrigger;

	RunController(RunTrigger runTrigger) {
		this.runTrigger = runTrigger;
	}

	/** 201 when this call started the run, 200 when today's run already exists. */
	@PostMapping("/trigger")
	ResponseEntity<RunTriggerResult> trigger(@RequestParam(defaultValue = "MANUAL") TriggerType type,
			@RequestParam(defaultValue = "FULL") RunMode mode) {
		RunTriggerResult result = runTrigger.trigger(type, mode);
		return ResponseEntity.status(result.started() ? HttpStatus.CREATED : HttpStatus.OK).body(result);
	}

}
