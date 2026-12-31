package com.jobhuntagent.app.llm;

import java.util.List;
import java.util.Set;

import com.jobhuntagent.app.settings.LlmSettings.Model;
import com.jobhuntagent.domain.LlmProvider;
import com.jobhuntagent.domain.LlmTask;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/** What every {@link ModelRouter} must do. The one under test knows a local model, a local verifier and Claude. */
abstract class ModelRouterContractTest {

	static final Model PRIMARY = new Model(LlmProvider.OLLAMA, "qwen");

	static final Model VERIFIER = new Model(LlmProvider.OLLAMA, "llama");

	static final Model CLAUDE = new Model(LlmProvider.CLAUDE, "sonnet");

	abstract ModelRouter router();

	@ParameterizedTest
	@EnumSource
	void freeModelsComeFirst(LlmTask task) {
		List<Model> models = router().candidates(task, false, Set.of());

		assertThat(models).first().extracting(Model::provider).isEqualTo(LlmProvider.OLLAMA);
		assertThat(models).last().isEqualTo(CLAUDE);
	}

	@Test
	void onlyClaudeCanSearchTheWeb() {
		assertThat(router().candidates(LlmTask.RESEARCH, true, Set.of())).containsExactly(CLAUDE);
	}

	@ParameterizedTest
	@EnumSource
	void anExcludedModelIsNeverChosen(LlmTask task) {
		for (Model model : List.of(PRIMARY, VERIFIER, CLAUDE)) {
			assertThat(router().candidates(task, false, Set.of(model))).isNotEmpty().doesNotContain(model);
		}
	}

}
