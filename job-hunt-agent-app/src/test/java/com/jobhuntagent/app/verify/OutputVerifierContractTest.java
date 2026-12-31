package com.jobhuntagent.app.verify;

import java.util.List;

import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.LlmSettings.Model;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.LlmProvider;
import com.jobhuntagent.domain.LlmTask;
import com.jobhuntagent.domain.Verdict;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** What every {@link OutputVerifier} must do. */
abstract class OutputVerifierContractTest {

	static final Model AUTHOR = new Model(LlmProvider.OLLAMA, "qwen");

	static final RunEvents EVENTS = mock();

	abstract OutputVerifier verifier();

	/** What the other model says next; null if there is none. */
	abstract void otherModelSays(String reply) throws Exception;

	/** Verdicts stored so far, the oldest first. */
	abstract List<String> storedVerdicts();

	@Test
	void goodWorkPasses() throws Exception {
		otherModelSays("{\"problems\": [], \"acceptable\": true}");

		assertThat(verifier().verify(draft("Hello Kim"), EVENTS)).isEqualTo(new Verification(Verdict.PASSED, List.of()));
		assertThat(storedVerdicts()).containsExactly("PASSED");
	}

	@Test
	void aBrokenRuleFailsWithoutAskingTheModel() throws Exception {
		otherModelSays("{\"problems\": [], \"acceptable\": true}");

		Verification verification = verifier().verify(draft("Hello [Name], this is far too long"), EVENTS);

		assertThat(verification.failed()).isTrue();
		assertThat(verification.problems()).hasSize(2);
		assertThat(storedVerdicts()).containsExactly("FAILED");
	}

	@Test
	void theOtherModelCanRejectIt() throws Exception {
		otherModelSays("{\"problems\": [\"Kim is not the manager.\"], \"acceptable\": false}");

		assertThat(verifier().verify(draft("Hello Kim"), EVENTS))
			.isEqualTo(new Verification(Verdict.FAILED, List.of("Kim is not the manager.")));
	}

	@Test
	void withoutAnotherModelTheRulesDecide() throws Exception {
		otherModelSays(null);

		assertThat(verifier().verify(draft("Hello Kim"), EVENTS).verdict()).isEqualTo(Verdict.RULES_ONLY);
	}

	@Test
	void workWithoutAModelIsCheckedByRules() throws Exception {
		Output done = Output.ofWork(AgentType.PORTAL_REFRESH, "portal:alpha", "today", Rule.holds(true, "Not today."));
		Output notDone = Output.ofWork(AgentType.PORTAL_REFRESH, "portal:alpha", "old", Rule.holds(false, "Not today."));

		assertThat(verifier().verify(done, EVENTS).verdict()).isEqualTo(Verdict.PASSED);
		assertThat(verifier().verify(notDone, EVENTS).problems()).containsExactly("Not today.");
		assertThat(storedVerdicts()).containsExactly("PASSED", "FAILED");
	}

	private static Output draft(String text) {
		return new Output(AgentType.EMAIL_DRAFTER, "job:1", LlmTask.DRAFT, AUTHOR, text,
				List.of(Rule.atMost(20), Rule.noPlaceholders()), "It wrote a greeting.");
	}

}
