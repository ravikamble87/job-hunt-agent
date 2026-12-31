package com.jobhuntagent.app.llm;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.ConcurrentHashMap;

import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.run.StepContext;
import com.jobhuntagent.app.settings.CostSettings;
import com.jobhuntagent.app.settings.LlmSettings;
import com.jobhuntagent.domain.LlmOutcome;
import com.jobhuntagent.domain.LlmProvider;
import com.jobhuntagent.domain.LlmTask;

import org.springframework.stereotype.Service;

/**
 * The only way to a model. Chooses it, keeps the limits, writes the ledger and shows the
 * question and the answer in the run viewer, so that no step can forget any of these.
 */
@Service
public class LlmClient {

	/** Limits of a plan last hours; asking again now and then finds out when they are over. */
	private static final Duration LIMIT_PAUSE = Duration.ofMinutes(30);

	/** Short, because the user can sign in at any moment. */
	private static final Duration SIGN_IN_PAUSE = Duration.ofMinutes(5);

	private final Map<LlmProvider, LlmGateway> gateways = new EnumMap<>(LlmProvider.class);

	private final Map<LlmProvider, Pause> pauses = new ConcurrentHashMap<>();

	private final LlmLedger ledger;

	private final LlmSettings settings;

	private final CostSettings cost;

	private final Clock clock;

	private record Pause(Instant until, LlmException reason) {
	}

	LlmClient(List<LlmGateway> gateways, LlmLedger ledger, LlmSettings settings, CostSettings cost,
			Clock clock) {
		this.cost = cost;
		gateways.forEach(gateway -> this.gateways.put(gateway.provider(), gateway));
		this.ledger = ledger;
		this.settings = settings;
		this.clock = clock;
	}

	/** For a step of the daily run. */
	public String ask(StepContext context, LlmRequest request) throws LlmException, InterruptedException {
		return ask(context.runId(), context.step().number(), context.events(), request);
	}

	/** Both ids are null for work beside the daily run; {@code stepNo} alone for work of a run outside of its steps. */
	public String ask(Long runId, Integer stepNo, RunEvents events, LlmRequest request)
			throws LlmException, InterruptedException {
		LlmSettings.Model choice = choose(request.task());
		LlmProvider provider = choice.provider();
		String name = provider.name().toLowerCase() + ":" + choice.model();
		LlmGateway gateway = gateways.get(provider);
		if (gateway == null || !gateway.configured()) {
			throw new LlmException(LlmOutcome.FAILED, name + " is not set up in private/config/settings.yaml.");
		}
		Pause pause = pauses.get(provider);
		if (pause != null && clock.instant().isBefore(pause.until())) {
			throw paused(events, name, pause.reason());
		}
		Integer cap = (provider == LlmProvider.CLAUDE) ? settings.claude().dailyCallCap() : null;
		OptionalLong call = ledger.start(runId, stepNo, provider, choice.model(), request.task(), cap);
		if (call.isEmpty()) {
			throw paused(events, name, new LlmException(LlmOutcome.LIMIT_REACHED,
					"Today's " + cap + " questions to Claude are used up. More tomorrow."));
		}
		events.prompt(name, request.prompt(), Map.of("task", request.task(), "webTools", request.tools()));
		long startedAt = System.nanoTime();
		try {
			LlmReply reply = gateway.call(choice.model(), request);
			Duration duration = since(startedAt);
			BigDecimal costInr = reply.costUsd().multiply(cost.usdToInr()).setScale(6, RoundingMode.HALF_UP);
			ledger.finish(call.getAsLong(), LlmOutcome.SUCCEEDED, reply.inputTokens(), reply.outputTokens(), costInr,
					duration);
			pauses.remove(provider);
			events.modelReply(new RunEvents.ModelReply(name, reply.text(), reply.inputTokens(), reply.outputTokens(),
					costInr, duration));
			return reply.text();
		}
		catch (LlmException ex) {
			finishFailed(call.getAsLong(), ex.outcome(), startedAt);
			if (!ex.paused()) {
				events.detail("The AI could not answer.", Map.of("model", name, "reason", ex.getMessage()));
				throw ex;
			}
			Duration length = (ex.outcome() == LlmOutcome.SIGNED_OUT) ? SIGN_IN_PAUSE : LIMIT_PAUSE;
			pauses.put(provider, new Pause(clock.instant().plus(length), ex));
			throw paused(events, name, ex);
		}
		catch (InterruptedException | RuntimeException ex) {
			finishFailed(call.getAsLong(), LlmOutcome.FAILED, startedAt);
			throw ex;
		}
	}

	private static LlmException paused(RunEvents events, String model, LlmException reason) {
		events.detail("The AI is paused. " + reason.getMessage(), Map.of("model", model, "reason", reason.outcome()));
		return new LlmException(reason.outcome(), "AI paused: " + reason.getMessage(), reason);
	}

	/**
	 * Simple tasks stay on this machine. The judge is a different model than the ones it judges.
	 * To be replaced by the model router, which learns from the results.
	 */
	private LlmSettings.Model choose(LlmTask task) {
		return settings.pinned().forTask(task).orElseGet(() -> switch (task) {
			case SCORE, EXTRACT -> new LlmSettings.Model(LlmProvider.OLLAMA, settings.ollama().primaryModel());
			case RESEARCH, DRAFT -> new LlmSettings.Model(LlmProvider.CLAUDE, settings.claude().model());
			case VERIFY -> new LlmSettings.Model(LlmProvider.OLLAMA, settings.ollama().verifierModel());
		});
	}

	private void finishFailed(long call, LlmOutcome outcome, long startedAt) {
		ledger.finish(call, outcome, 0, 0, BigDecimal.ZERO, since(startedAt));
	}

	private static Duration since(long startedAt) {
		return Duration.ofNanos(System.nanoTime() - startedAt);
	}

}
