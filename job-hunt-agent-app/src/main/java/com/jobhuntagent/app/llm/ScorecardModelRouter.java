package com.jobhuntagent.app.llm;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.jobhuntagent.app.settings.LlmSettings;
import com.jobhuntagent.app.settings.LlmSettings.Model;
import com.jobhuntagent.domain.LlmProvider;
import com.jobhuntagent.domain.LlmTask;

import org.springframework.stereotype.Component;

/**
 * Free first: the model on this machine, then the free tier of Gemini, then Claude. A model whose
 * work the verifier often rejects moves behind the others for that kind of task.
 */
@Component
class ScorecardModelRouter implements ModelRouter {

	/** Before that many verdicts, bad luck and bad work look the same. */
	static final int ENOUGH_CHECKS = 10;

	static final double GOOD_ENOUGH = 0.7;

	private final Map<LlmProvider, LlmGateway> gateways = new EnumMap<>(LlmProvider.class);

	private final LlmSettings settings;

	private final ModelScorecard scorecard;

	private final PaidServices paidServices;

	ScorecardModelRouter(List<LlmGateway> gateways, LlmSettings settings, ModelScorecard scorecard,
			PaidServices paidServices) {
		gateways.forEach(gateway -> this.gateways.put(gateway.provider(), gateway));
		this.settings = settings;
		this.scorecard = scorecard;
		this.paidServices = paidServices;
	}

	@Override
	public List<Model> candidates(LlmTask task, boolean webAccess, Set<Model> excluded) {
		Optional<Model> pinned = settings.pinned().forTask(task).filter(model -> !excluded.contains(model));
		// The verifier cannot be pinned to the model it has to check; then the others follow.
		List<Model> models = pinned.isPresent() ? List.of(pinned.get()) : inOrder(task);
		return models.stream()
			.filter(model -> !excluded.contains(model))
			.filter(model -> !webAccess || model.provider() == LlmProvider.CLAUDE)
			.filter(this::usable)
			.toList();
	}

	private List<Model> inOrder(LlmTask task) {
		Model primary = new Model(LlmProvider.OLLAMA, settings.ollama().primaryModel());
		Model verifier = new Model(LlmProvider.OLLAMA, settings.ollama().verifierModel());
		List<Model> freeFirst = new ArrayList<>((task == LlmTask.VERIFY) ? List.of(verifier, primary) : List.of(primary));
		freeFirst.add(new Model(LlmProvider.GEMINI, settings.gemini().model()));
		freeFirst.add(new Model(LlmProvider.CLAUDE, settings.claude().model()));
		Map<Boolean, List<Model>> byQuality = freeFirst.stream()
			.collect(Collectors.partitioningBy(model -> goodEnough(task, model)));
		return Stream.concat(byQuality.get(true).stream(), byQuality.get(false).stream()).toList();
	}

	private boolean goodEnough(LlmTask task, Model model) {
		return scorecard.quality(task, model)
			.filter(quality -> quality.checks() >= ENOUGH_CHECKS)
			.map(quality -> quality.passed() >= GOOD_ENOUGH * quality.checks())
			.orElse(true);
	}

	private boolean usable(Model model) {
		LlmGateway gateway = gateways.get(model.provider());
		return gateway != null && gateway.configured() && (!gateway.paid() || paidServices.allowed(gateway.provider().name()));
	}

}
