package com.jobhuntagent.app.linkedin;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.jobhuntagent.app.company.TargetCompanies;
import com.jobhuntagent.app.company.TargetCompanyResearcher;
import com.jobhuntagent.app.outreach.OutreachPlanner;
import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.AgentRunner.Outcome;
import com.jobhuntagent.app.run.AgentRuns;
import com.jobhuntagent.app.run.PhaseWork;
import com.jobhuntagent.app.settings.LinkedInSettings;
import com.jobhuntagent.domain.AgentRunStatus;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.Phase;

import org.springframework.stereotype.Component;

/**
 * Phase 3: finds companies, then roles at them, and people where there is no role. People are
 * also looked for at companies with a good job for which nobody is known yet, wherever that job
 * was found.
 */
@Component
class TargetCompaniesPhase implements PhaseWork {

	private final AgentRunner runner;

	private final AgentRuns runs;

	private final TargetCompanyResearcher researcher;

	private final TargetCompanies companies;

	private final LinkedInBrowser browser;

	private final LinkedInJobSearcher jobSearcher;

	private final LinkedInContactFinder contactFinder;

	private final OutreachPlanner planner;

	private final LinkedInSettings settings;

	TargetCompaniesPhase(AgentRunner runner, AgentRuns runs, TargetCompanyResearcher researcher, TargetCompanies companies,
			LinkedInBrowser browser, LinkedInJobSearcher jobSearcher, LinkedInContactFinder contactFinder, OutreachPlanner planner,
			LinkedInSettings settings) {
		this.runner = runner;
		this.runs = runs;
		this.researcher = researcher;
		this.companies = companies;
		this.browser = browser;
		this.jobSearcher = jobSearcher;
		this.contactFinder = contactFinder;
		this.planner = planner;
		this.settings = settings;
	}

	@Override
	public Phase phase() {
		return Phase.TARGET_COMPANIES;
	}

	@Override
	public Result run(Context context) throws InterruptedException {
		List<Outcome> outcomes = new ArrayList<>();
		// It costs one of the few calls of the day, so not again after a problem further down.
		if (runs.findOfRun(context.runId()).stream()
			.noneMatch(run -> run.agent() == AgentType.COMPANY_RESEARCH && run.status() == AgentRunStatus.DONE)) {
			outcomes.add(runner.run(AgentRunner.WEB, AgentType.COMPANY_RESEARCH, context.runId(),
					progress -> "I found " + researcher.research(context.runId(), progress) + " companies."));
		}
		if (browser.enabled()) {
			onLinkedIn(context, outcomes);
		}
		outcomes.add(runner.run(AgentRunner.DRAFTS, AgentType.INVITE_DRAFTER, context.runId(), progress -> {
			int written = planner.propose(settings.draftsForTopN(), null, context.runId(), progress);
			String message = "I wrote " + written + " messages for you to check.";
			if (written > 0) {
				return message;
			}
			return (message + " " + planner.whyNone(null)).strip()
					+ (browser.enabled() ? "" : " LinkedIn, where I look for people, is switched off.");
		}));
		return new Result(outcomes.stream().allMatch(Outcome::done),
				String.join(" ", outcomes.stream().map(Outcome::message).toList()));
	}

	private void onLinkedIn(Context context, List<Outcome> outcomes) throws InterruptedException {
		List<String> due = companies.dueOnLinkedIn(settings.maxCompaniesPerRun());
		Set<String> withoutRole = new LinkedHashSet<>(due);
		if (!due.isEmpty()) {
			outcomes.add(runner.runWhenFree(LinkedInBrowser.PLACE, AgentType.LINKEDIN_JOB_SEARCH, context.runId(), progress -> {
				int found = 0;
				try (LinkedInBrowser.Visit visit = browser.read(progress)) {
					for (String company : due) {
						int roles = jobSearcher.search(visit, company, context.runId(), progress);
						if (roles > 0) {
							withoutRole.remove(company);
							companies.checkedOnLinkedIn(company);
						}
						found += roles;
					}
				}
				return "I found " + found + " open roles at " + due.size() + " companies.";
			}));
			// A page that LinkedIn uses to say stop is not followed by another visit.
			if (!outcomes.getLast().done()) {
				return;
			}
		}
		// First where there is a job to talk about.
		Set<String> toVisit = new LinkedHashSet<>(planner.companiesWithoutContact(settings.maxCompaniesPerRun()));
		toVisit.addAll(withoutRole);
		if (!toVisit.isEmpty()) {
			outcomes.add(runner.runWhenFree(LinkedInBrowser.PLACE, AgentType.LINKEDIN_CONTACT_FINDER, context.runId(), progress -> {
				int found = 0;
				List<String> chosen = toVisit.stream().limit(settings.maxCompaniesPerRun()).toList();
				try (LinkedInBrowser.Visit visit = browser.read(progress)) {
					for (String company : chosen) {
						found += contactFinder.find(visit, company, progress);
						companies.checkedOnLinkedIn(company);
					}
				}
				return "I found " + found + " people at " + chosen.size() + " companies.";
			}));
		}
	}

}
