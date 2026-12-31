package com.jobhuntagent.app.sweep;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.PhaseWork;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.domain.Phase;

import org.springframework.stereotype.Component;

/** Phase 1: all job portals at once, as far as the settings allow, each with agents of its own. */
@Component
class PortalsPhase implements PhaseWork {

	private static final Duration TO_STOP = Duration.ofSeconds(20);

	private final PortalSearch search;

	PortalsPhase(PortalSearch search) {
		this.search = search;
	}

	@Override
	public Phase phase() {
		return Phase.PORTALS;
	}

	@Override
	public Result run(Context context) throws InterruptedException {
		List<PortalSettings> portals = search.searchable();
		List<String> gaps = new CopyOnWriteArrayList<>();
		AtomicInteger done = new AtomicInteger();
		List<Thread> workers = portals.stream()
			.map(portal -> Thread.ofPlatform().name("portal-" + portal.name()).start(() -> {
				Optional<AgentRunner.Outcome> outcome = search.search(portal, context.runId());
				if (outcome.isPresent() && outcome.get().done()) {
					done.incrementAndGet();
				}
				else {
					gaps.add(portal.name() + ": "
							+ outcome.map(AgentRunner.Outcome::message).orElse("somebody is already working there."));
				}
			}))
			.toList();
		try {
			for (Thread worker : workers) {
				worker.join();
			}
		}
		catch (InterruptedException ex) {
			// Not the workers themselves: only the search knows when an interrupt is safe.
			search.stopAll("The time was up. What I found is saved.");
			for (Thread worker : workers) {
				worker.join(TO_STOP);
			}
			throw ex;
		}
		String message = done + " of " + portals.size() + " websites done.";
		return gaps.isEmpty() ? Result.complete(message) : Result.incomplete(message + " " + String.join(" ", gaps));
	}

}
