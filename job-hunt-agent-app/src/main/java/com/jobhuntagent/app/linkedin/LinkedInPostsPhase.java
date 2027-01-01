package com.jobhuntagent.app.linkedin;

import com.jobhuntagent.app.outreach.OutreachPlanner;
import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.AgentRunner.Outcome;
import com.jobhuntagent.app.run.PhaseWork;
import com.jobhuntagent.app.settings.LinkedInSettings;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.JobSource;
import com.jobhuntagent.domain.Phase;

import org.springframework.stereotype.Component;

/** Phase 2: hiring posts, and a first message to the authors of the best ones. */
@Component
class LinkedInPostsPhase implements PhaseWork {

	private final AgentRunner runner;

	private final LinkedInBrowser browser;

	private final LinkedInPostScout scout;

	private final OutreachPlanner planner;

	private final LinkedInSettings settings;

	LinkedInPostsPhase(AgentRunner runner, LinkedInBrowser browser, LinkedInPostScout scout, OutreachPlanner planner,
			LinkedInSettings settings) {
		this.runner = runner;
		this.browser = browser;
		this.scout = scout;
		this.planner = planner;
		this.settings = settings;
	}

	@Override
	public Phase phase() {
		return Phase.LINKEDIN_POSTS;
	}

	@Override
	public Result run(Context context) throws InterruptedException {
		if (!browser.enabled()) {
			return Result.complete("LinkedIn is switched off in the settings.");
		}
		Outcome scouted = runner.runWhenFree(LinkedInBrowser.PLACE, AgentType.LINKEDIN_POST_SCOUT, context.runId(),
				progress -> "I found " + scout.scout(context.runId(), progress) + " new hiring posts.");
		// Also after a problem: what was found before it is saved.
		Outcome drafted = runner.run(AgentRunner.DRAFTS, AgentType.INVITE_DRAFTER, context.runId(), progress -> {
			int written = planner.propose(settings.draftsForTopN(), JobSource.LINKEDIN_POST, context.runId(), progress);
			String message = "I wrote " + written + " messages for you to check.";
			return (written > 0) ? message : (message + " " + planner.whyNone(JobSource.LINKEDIN_POST)).strip();
		});
		return new Result(scouted.done() && drafted.done(), scouted.message() + " " + drafted.message());
	}

}
