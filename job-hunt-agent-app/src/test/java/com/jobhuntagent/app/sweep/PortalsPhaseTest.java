package com.jobhuntagent.app.sweep;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.AgentRunner.Outcome;
import com.jobhuntagent.app.run.AgentRuns;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.run.PhaseWork;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.domain.ActionStatus;
import com.jobhuntagent.domain.AgentRunStatus;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.ApplyMethod;
import com.jobhuntagent.domain.ApplyMode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.InOrder;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class PortalsPhaseTest {

	private static final Outcome DONE = new Outcome(AgentRunStatus.DONE, null);

	private static final Outcome STOPPED = new Outcome(AgentRunStatus.STOPPED, "Please sign in.");

	private final PortalSettings alpha = portal("alpha", true);

	private final PortalSettings beta = portal("beta", true);

	private final PortalBrowser browser = Mockito.mock(PortalBrowser.class);

	private final PortalTab window = Mockito.mock(PortalTab.class);

	private final PortalRefreshAgent refreshAgent = Mockito.mock(PortalRefreshAgent.class);

	private final PortalSearch search = Mockito.mock(PortalSearch.class);

	private final PortalApply apply = Mockito.mock(PortalApply.class);

	private final ApplyActions actions = Mockito.mock(ApplyActions.class);

	private final AgentRunner runner = Mockito.mock(AgentRunner.class);

	private final AgentRuns runs = Mockito.mock(AgentRuns.class);

	private final JobHuntSettings settings = Mockito.mock(JobHuntSettings.class, Answers.RETURNS_DEEP_STUBS);

	private final PhaseWork.Context context = new PhaseWork.Context(7, LocalDate.of(2026, 12, 19), Instant.now().plusSeconds(60));

	@BeforeEach
	void everythingWorks() throws Exception {
		given(settings.portals()).willReturn(List.of(alpha, beta, portal("gamma", false), portal(PortalSettings.LINKEDIN, true)));
		given(browser.openTab(anyString())).willReturn(window);
		given(settings.run().maxParallelPortals()).willReturn(2);
		given(settings.apply().minMatchScore()).willReturn(8);
		given(settings.apply().mode()).willReturn(ApplyMode.APPROVE_FIRST);
		given(refreshAgent.canRefresh(any())).willReturn(true);
		given(search.canSearch(any())).willReturn(true);
		given(apply.canApply(any())).willReturn(true);
		given(apply.apply(any(), anyLong())).willReturn(Optional.empty());
		given(search.search(any(), anyLong())).willReturn(Optional.of(DONE));
		given(runner.run(anyString(), any(), any(), any())).willReturn(DONE);
	}

	@Test
	void eachPortalIsRefreshedSearchedAndAppliedTo() throws Exception {
		assertThat(phase().run(context)).isEqualTo(PhaseWork.Result.complete("2 of 2 websites done."));

		InOrder order = Mockito.inOrder(runner, search, actions, apply);
		order.verify(runner).run(eq("alpha"), eq(AgentType.PORTAL_REFRESH), eq(7L), any());
		order.verify(search).search(alpha, 7);
		order.verify(actions).propose(List.of("alpha"), 8, ActionStatus.PROPOSED, 7L);
		order.verify(apply).apply(alpha, 7);
		verify(search).search(beta, 7);
		// LinkedIn is only for the LinkedIn agents.
		Mockito.verify(runner, never()).run(eq(PortalSettings.LINKEDIN), any(), any(), any());
		Mockito.verify(search, Mockito.times(2)).search(any(), anyLong());
	}

	@Test
	void ifChromeDoesNotOpenThereIsOneMessageAndNoAgent() throws Exception {
		given(browser.openTab(anyString())).willThrow(new AgentStoppedException("Close the window."));

		assertThat(phase().run(context)).isEqualTo(PhaseWork.Result.incomplete("No website was visited. Close the window."));

		Mockito.verifyNoInteractions(runner, search, apply);
		verify(actions).settleApplied();
	}

	@Test
	void theWindowStaysOpenUntilAllAreDone() throws Exception {
		phase().run(context);

		InOrder order = Mockito.inOrder(browser, search, window);
		order.verify(browser).openTab(anyString());
		order.verify(search, Mockito.times(2)).search(any(), anyLong());
		order.verify(window).close();
	}

	@Test
	void onlyTheSettingsCanApproveWithoutTheUser() throws Exception {
		given(settings.apply().mode()).willReturn(ApplyMode.DURING_SWEEP);

		phase().run(context);

		verify(actions).propose(List.of("alpha"), 8, ActionStatus.APPROVED, 7L);
	}

	@Test
	void aProblemStopsNothingElse() throws Exception {
		given(runner.run(eq("alpha"), any(), any(), any())).willReturn(STOPPED);
		given(search.search(beta, 7)).willReturn(Optional.of(STOPPED));

		PhaseWork.Result result = phase().run(context);

		assertThat(result.complete()).isFalse();
		assertThat(result.message()).startsWith("0 of 2 websites done.").contains("alpha: Please sign in.", "beta: Please sign in.");
		verify(search).search(alpha, 7);
		verify(apply).apply(beta, 7);
	}

	@Test
	void whatIsDoneIsNotDoneAgain() throws Exception {
		given(runs.findOfRun(7)).willReturn(List.of(new AgentRuns.AgentRun(1, 7L, "alpha", AgentType.PORTAL_SEARCH,
				AgentRunStatus.DONE, null, 0, 0, 0, 0, null, null, Instant.now(), Instant.now())));

		phase().run(context);

		verify(search, never()).search(alpha, 7);
		verify(search).search(beta, 7);
	}

	@Test
	void notMorePortalsAtOnceThanAllowed() throws Exception {
		given(settings.run().maxParallelPortals()).willReturn(1);
		AtomicInteger now = new AtomicInteger();
		AtomicInteger most = new AtomicInteger();
		given(search.search(any(), anyLong())).willAnswer(call -> {
			most.accumulateAndGet(now.incrementAndGet(), Math::max);
			Thread.sleep(50);
			now.decrementAndGet();
			return Optional.of(DONE);
		});

		phase().run(context);

		assertThat(most).hasValue(1);
	}

	/** The phase must not leave threads behind, and must not cut off an application. */
	@Test
	void whenTheTimeIsUpAnApplicationMayFinish() throws Exception {
		CountDownLatch applying = new CountDownLatch(1);
		CountDownLatch stop = new CountDownLatch(1);
		AtomicReference<Thread> worker = new AtomicReference<>();
		AtomicReference<Boolean> cutOff = new AtomicReference<>();
		given(settings.portals()).willReturn(List.of(alpha));
		given(apply.isWorking(any())).willAnswer(call -> call.getArgument(0) == worker.get());
		Mockito.doAnswer(call -> {
			stop.countDown();
			return null;
		}).when(apply).stopAll();
		given(apply.apply(any(), anyLong())).willAnswer(call -> {
			worker.set(Thread.currentThread());
			applying.countDown();
			stop.await();
			Thread.sleep(200);
			cutOff.set(Thread.currentThread().isInterrupted());
			return Optional.of(DONE);
		});
		AtomicReference<Throwable> thrown = new AtomicReference<>();
		Thread phase = Thread.ofPlatform().start(() -> {
			try {
				phase().run(context);
			}
			catch (InterruptedException ex) {
				thrown.set(ex);
			}
		});
		assertThat(applying.await(5, TimeUnit.SECONDS)).isTrue();

		phase.interrupt();
		phase.join(5000);

		assertThat(phase.isAlive()).isFalse();
		assertThat(thrown.get()).isInstanceOf(InterruptedException.class);
		assertThat(cutOff.get()).isFalse();
	}

	private PortalsPhase phase() {
		return new PortalsPhase(browser, refreshAgent, search, apply, actions, runner, runs, settings);
	}

	private static PortalSettings portal(String name, boolean enabled) {
		return new PortalSettings(name, "https://" + name + ".example.com", enabled, List.of(ApplyMethod.QUICK), List.of("java"),
				5, 1, 2, 5, null, "a[href*='/job']", null, null);
	}

}
