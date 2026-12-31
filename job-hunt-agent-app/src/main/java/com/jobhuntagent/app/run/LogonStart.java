package com.jobhuntagent.app.run;

import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.domain.TriggerType;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** The shortcut in the Startup folder of Windows starts the app with {@code --logon}: then the run of the day starts too. */
@Component
class LogonStart {

	private final DailyRunOrchestrator orchestrator;

	private final JobHuntSettings settings;

	private final ApplicationArguments arguments;

	LogonStart(DailyRunOrchestrator orchestrator, JobHuntSettings settings, ApplicationArguments arguments) {
		this.orchestrator = orchestrator;
		this.settings = settings;
		this.arguments = arguments;
	}

	/** Last, because others first close what was cut off when the app ended. */
	@Order(Ordered.LOWEST_PRECEDENCE)
	@EventListener(ApplicationReadyEvent.class)
	void start() {
		if (arguments.containsOption("logon") && settings.run().autoStartAtLogon()) {
			orchestrator.trigger(TriggerType.LOGON);
		}
	}

}
