package com.jobhuntagent.app.llm;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.CostSettings;
import com.jobhuntagent.app.settings.LlmSettings;
import com.jobhuntagent.domain.LlmOutcome;
import com.jobhuntagent.domain.LlmProvider;

import org.springframework.stereotype.Service;

/**
 * The only way to a model. Asks the router for one, keeps the limits, writes the ledger and
 * shows the question and the answer in the journal, so that no agent can forget any of these.
 */
@Service
public class LlmClient {

	/** Limits of a plan last hours; asking again now and then finds out when they are over. */
	private static final Duration LIMIT_PAUSE = Duration.ofMinutes(30);

	/** Short, because the user can sign in at any moment. */
	private static final Duration SIGN_IN_PAUSE = Duration.ofMinutes(5);

	private final Map<LlmProvider, LlmGateway> gateways = new EnumMap<>(LlmProvider.class);

	private final Map<LlmProvider, Pause> pauses = new ConcurrentHashMap<>();

	private final ModelRouter router;

	private final LlmLedger ledger;

	private final LlmSettings settings;

	private final CostSettings cost;

	private final Clock clock;

	private record Pause(Instant until, LlmException reason) {
	}

	LlmClient(List<LlmGateway> gateways, ModelRouter router, LlmLedger ledger, LlmSettings settings, CostSettings cost,
			Clock clock) {
		this.router = router;
		this.cost = cost;
		gateways.forEach(gateway -> this.gateways.put(gateway.provider(), gateway));
		this.ledger = ledger;
		this.settings = settings;
		this.clock = clock;
	}

	/**
	 * Asks the first model that can answer. If one is paused or fails, the next one gets the
	 * question; the exception is the one of the last.
	 */
	public ModelAnswer ask(Caller caller, LlmRequest request) throws LlmException, InterruptedException {
		return ask(caller, request, Set.of());
	}

	/** Asks any model but {@code author}, so that none judges its own work. */
	public ModelAnswer askAnother(Caller caller, LlmRequest request, LlmSettings.Model author)
			throws LlmException, InterruptedException {
		return ask(caller, request, (author != null) ? Set.of(author) : Set.of());
	}

	private ModelAnswer ask(Caller caller, LlmRequest request, Set<LlmSettings.Model> excluded)
			throws LlmException, InterruptedException {
		LlmException last = new LlmException(LlmOutcome.FAILED,
				"No model is set up for this. See models in private/config/settings.yaml.");
		for (LlmSettings.Model model : router.candidates(request.task(), !request.tools().isEmpty(), excluded)) {
			try {
				return new ModelAnswer(ask(caller, model, request), model);
			}
			catch (LlmException ex) {
				last = ex;
			}
		}
		throw last;
	}

	/** The pauses that are going on, for the dashboard: the provider and the reason. */
	public Map<LlmProvider, String> paused() {
		Map<LlmProvider, String> reasons = new EnumMap<>(LlmProvider.class);
		pauses.forEach((provider, pause) -> {
			if (clock.instant().isBefore(pause.until())) {
				reasons.put(provider, pause.reason().getMessage());
			}
		});
		return reasons;
	}

	/** The estimated cost of this month in rupees. */
	public BigDecimal spentThisMonth() {
		return ledger.spentThisMonth();
	}

	public int claudeCallsToday() {
		return ledger.callsToday(LlmProvider.CLAUDE);
	}

	/** The configured services that cost money per call. The user has to allow each of them. */
	public List<String> paidServices() {
		return gateways.values()
			.stream()
			.filter(gateway -> gateway.configured() && gateway.paid())
			.map(gateway -> gateway.provider().name())
			.toList();
	}

	private String ask(Caller caller, LlmSettings.Model model, LlmRequest request)
			throws LlmException, InterruptedException {
		LlmProvider provider = model.provider();
		RunEvents events = caller.events();
		String name = model.label();
		LlmGateway gateway = gateways.get(provider);
		Pause pause = pauses.get(provider);
		if (pause != null && clock.instant().isBefore(pause.until())) {
			throw paused(events, name, pause.reason());
		}
		boolean costs = provider == LlmProvider.CLAUDE || gateway.paid();
		long call;
		try {
			call = ledger.start(caller, model, request, costs
					? new LlmLedger.Limits(settings.claude().dailyCallCap(),
							settings.claude().maxBudgetUsdPerCall().multiply(cost.usdToInr()), cost.monthlyLimitInr())
					: null);
		}
		catch (LlmException ex) {
			throw paused(events, name, ex);
		}
		events.prompt(name, request.prompt(), Map.of("task", request.task(), "webTools", request.tools()));
		long startedAt = System.nanoTime();
		try {
			LlmReply reply = gateway.call(model.model(), request);
			Duration duration = since(startedAt);
			BigDecimal costInr = reply.costUsd().multiply(cost.usdToInr()).setScale(6, RoundingMode.HALF_UP);
			ledger.finish(call, LlmOutcome.SUCCEEDED, reply.text(), reply.inputTokens(), reply.outputTokens(), costInr,
					duration);
			pauses.remove(provider);
			events.modelReply(new RunEvents.ModelReply(name, reply.text(), reply.inputTokens(), reply.outputTokens(),
					costInr, duration));
			return reply.text();
		}
		catch (LlmException ex) {
			finishFailed(call, ex.outcome(), startedAt);
			if (!ex.paused()) {
				events.detail("The AI could not answer.", Map.of("model", name, "reason", ex.getMessage()));
				throw ex;
			}
			Duration length = (ex.outcome() == LlmOutcome.SIGNED_OUT) ? SIGN_IN_PAUSE : LIMIT_PAUSE;
			pauses.put(provider, new Pause(clock.instant().plus(length), ex));
			throw paused(events, name, ex);
		}
		catch (InterruptedException | RuntimeException ex) {
			finishFailed(call, LlmOutcome.FAILED, startedAt);
			throw ex;
		}
	}

	private static LlmException paused(RunEvents events, String model, LlmException reason) {
		events.detail("The AI is paused. " + reason.getMessage(), Map.of("model", model, "reason", reason.outcome()));
		return new LlmException(reason.outcome(), "AI paused: " + reason.getMessage(), reason);
	}

	private void finishFailed(long call, LlmOutcome outcome, long startedAt) {
		ledger.finish(call, outcome, null, 0, 0, BigDecimal.ZERO, since(startedAt));
	}

	private static Duration since(long startedAt) {
		return Duration.ofNanos(System.nanoTime() - startedAt);
	}

}
