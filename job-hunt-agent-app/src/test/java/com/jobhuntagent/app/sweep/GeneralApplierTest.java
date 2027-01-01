package com.jobhuntagent.app.sweep;

import java.time.Duration;
import java.util.List;

import com.jobhuntagent.app.answers.ScreeningAnswers.Unknown;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.app.sweep.PortalApplier.Applied;
import com.jobhuntagent.app.sweep.PortalApplier.LeftToUser;
import com.jobhuntagent.app.sweep.PortalApplier.Ready;
import com.jobhuntagent.app.sweep.PortalApplier.Unclear;
import com.jobhuntagent.app.sweep.PortalApplierContractTest.ScriptedTab;
import com.jobhuntagent.domain.ApplyMethod;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** Not the contract test: this one leaves every question to the user, and the contract wants answers. */
class GeneralApplierTest {

	private static final String URL = "https://alpha.example.com/job-1";

	private static final String JOB = "<h1>Java Lead</h1><button>Apply</button><a href='/x'>Apply with a friend</a>";

	private final GeneralApplier applier = new GeneralApplier(portal(new PortalSettings.Apply("Apply",
			"application has been submitted", "Applied")), Duration.ZERO);

	static PortalSettings portal(PortalSettings.Apply apply) {
		return new PortalSettings("alpha", "https://alpha.example.com", true, List.of(ApplyMethod.QUICK), List.of("java"), 5,
				1, 2, 5, "https://alpha.example.com/search?q={query}", "a[href*='/job']", null, apply);
	}

	@Test
	void preparingClicksNothing() throws Exception {
		ScriptedTab tab = new ScriptedTab(JOB);

		assertThat(applier.prepare(tab, URL)).isEqualTo(new Ready());
		assertThat(tab.actions).isEmpty();
		assertThat(applier.prepare(new ScriptedTab("<h1>Lead</h1><button>Applied</button>"), URL)).isEqualTo(new Applied());
		assertThat(applier.prepare(new ScriptedTab("<h1>Lead</h1><a>Apply on company website</a>"), URL))
			.isInstanceOf(LeftToUser.class);
		assertThatExceptionOfType(AgentStoppedException.class)
			.isThrownBy(() -> applier.prepare(new ScriptedTab(JOB + "<a href='/login'>Sign in</a>"), URL))
			.withMessageContaining("signed in");
	}

	/** Found out before the job is reserved, or nobody could say that nothing was sent. */
	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			<button>Apply</button><a href='#'>Apply</a> | 2 buttons
			<button hidden>Apply</button>               | cannot see it
			""")
	void withoutOneClearButtonTheJobIsLeftToTheUser(String buttons, String reason) throws Exception {
		ScriptedTab tab = new ScriptedTab("<h1>Lead</h1>" + buttons);

		assertThat(applier.prepare(tab, URL)).isInstanceOfSatisfying(LeftToUser.class,
				left -> assertThat(left.reason()).contains(reason));
		assertThat(tab.kept).isTrue();
		assertThat(tab.actions).isEmpty();
	}

	@Test
	void aHiddenSecondButtonDoesNotMatter() throws Exception {
		assertThat(applier.prepare(new ScriptedTab(JOB + "<button hidden>Apply</button>"), URL)).isEqualTo(new Ready());
	}

	@Test
	void onlyTheWordsOfThePortalCountAsSent() throws Exception {
		assertThat(submit(new ScriptedTab(JOB, "<p>Your application has been submitted successfully!</p>"))).isEqualTo(new Applied());
		ScriptedTab silent = new ScriptedTab(JOB, JOB);
		assertThat(submit(silent)).isInstanceOf(Unclear.class);
		assertThat(silent.kept).isTrue();
	}

	@Test
	void aQuestionIsLeftToTheUser() throws Exception {
		ScriptedTab tab = new ScriptedTab(JOB, JOB + "<form><label>Years of Java?<input type=text></label></form>");

		assertThat(submit(tab)).isInstanceOf(LeftToUser.class);
		assertThat(tab.typed).isEmpty();
	}

	private PortalApplier.Result submit(ScriptedTab tab) throws Exception {
		return applier.submit(tab, URL, question -> new Unknown("not asked"), Mockito.mock(RunEvents.class));
	}

}
