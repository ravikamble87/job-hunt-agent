package com.jobhuntagent.app.run;

import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.domain.TriggerType;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.Mockito;

import org.springframework.boot.DefaultApplicationArguments;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LogonStartTest {

	private final DailyRunOrchestrator orchestrator = Mockito.mock();

	private final JobHuntSettings settings = Mockito.mock(JobHuntSettings.class, Answers.RETURNS_DEEP_STUBS);

	@Test
	void onlyALogonStartsTheRunAndOnlyIfTheUserWantsIt() {
		start(true);
		start(false, "--logon");
		verify(orchestrator, never()).trigger(any());

		start(true, "--logon");
		verify(orchestrator, times(1)).trigger(TriggerType.LOGON);
	}

	private void start(boolean wanted, String... arguments) {
		when(settings.run()).thenReturn(new JobHuntSettings.Run(wanted, 60, 4));
		new LogonStart(orchestrator, settings, new DefaultApplicationArguments(arguments)).start();
	}

}
