package com.jobhuntagent.app.sweep;

import java.time.Clock;
import java.util.Optional;

import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.AgentRuns;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.app.sweep.PortalApplierContractTest.ScriptedTab;
import com.jobhuntagent.domain.AgentRunStatus;
import com.jobhuntagent.domain.AgentType;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;

/** What every {@link PortalRefreshAgent} has to do. The pages are invented. */
abstract class PortalRefreshAgentContractTest {

	/** An agent for which the browser shows this tab. */
	abstract PortalRefreshAgent agent(ScriptedTab tab);

	abstract PortalSettings portal();

	abstract PortalSettings portalWithoutProfile();

	/** A profile that was last changed on an earlier day. */
	abstract String oldProfile();

	/** The same after a change today. */
	abstract String freshProfile();

	@Test
	void theProfileIsFreshAfterwards() throws Exception {
		ScriptedTab tab = new ScriptedTab(oldProfile(), freshProfile());

		assertThat(refresh(tab).status()).isEqualTo(AgentRunStatus.DONE);
		assertThat(tab.uploaded).hasSize(1);
	}

	@Test
	void aProfileThatIsFreshAlreadyIsLeftAlone() throws Exception {
		ScriptedTab tab = new ScriptedTab(freshProfile());

		assertThat(refresh(tab).done()).isTrue();
		assertThat(tab.uploaded).isEmpty();
	}

	/** Once more, and then the user has to look. */
	@Test
	void withoutAProofItDoesNotCount() throws Exception {
		ScriptedTab tab = new ScriptedTab(oldProfile(), oldProfile());

		assertThat(refresh(tab)).satisfies(outcome -> {
			assertThat(outcome.status()).isEqualTo(AgentRunStatus.STOPPED);
			assertThat(outcome.message()).contains("look at your profile");
		});
		assertThat(tab.uploaded).hasSize(2);
		assertThat(tab.kept).isTrue();
	}

	@Test
	void aPortalWithoutADescribedProfileIsNotRefreshed() {
		assertThat(agent(new ScriptedTab("")).canRefresh(portal())).isTrue();
		assertThat(agent(new ScriptedTab("")).canRefresh(portalWithoutProfile())).isFalse();
	}

	private AgentRunner.Outcome refresh(ScriptedTab tab) throws InterruptedException {
		AgentRuns runs = Mockito.mock(AgentRuns.class);
		Mockito.when(runs.start("alpha", AgentType.PORTAL_REFRESH, null)).thenReturn(Optional.of(1L));
		Mockito.when(runs.events(1)).thenReturn(Mockito.mock(RunEvents.class));
		return new AgentRunner(runs, Clock.systemUTC()).run("alpha", AgentType.PORTAL_REFRESH, null,
				progress -> agent(tab).refresh(portal(), progress));
	}

}
