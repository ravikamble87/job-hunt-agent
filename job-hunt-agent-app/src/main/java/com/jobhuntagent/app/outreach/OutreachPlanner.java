package com.jobhuntagent.app.outreach;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.jobhuntagent.app.outreach.Contacts.Candidate;
import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.sweep.JobFingerprint;
import com.jobhuntagent.domain.ActionType;
import com.jobhuntagent.domain.JobSource;

import org.springframework.stereotype.Component;

/**
 * Decides who is written to about which job, and has the messages drafted.
 * <p>
 * Each job gets one contact, and two jobs at a company get two different ones. Only if a
 * company has a single known contact, that person gets one message about all of its jobs. Nobody
 * who has not answered yet gets a second message.
 */
@Component
public class OutreachPlanner {

	record Plan(Contact contact, List<OutreachJob> jobs) {
	}

	private final Proposals proposals;

	private final Contacts contacts;

	private final Map<ActionType, OutreachDrafter> drafters = new EnumMap<>(ActionType.class);

	private final int minScore;

	OutreachPlanner(Proposals proposals, Contacts contacts, List<OutreachDrafter> drafters, JobHuntSettings settings) {
		this.proposals = proposals;
		this.contacts = contacts;
		drafters.forEach(drafter -> this.drafters.put(drafter.type(), drafter));
		this.minScore = settings.apply().minMatchScore();
	}

	/** Proposes at most {@code most} messages, about the best jobs first. Returns how many there are. */
	public int propose(int most, JobSource source, Long runId, Progress progress) throws InterruptedException {
		int added = 0;
		for (Plan plan : plan(proposals.openJobs(minScore, source), contacts.findAllowed())) {
			if (added == most) {
				break;
			}
			if (Thread.interrupted()) {
				throw new InterruptedException();
			}
			progress.doing("Writing a message about \"" + plan.jobs().getFirst().title() + "\".");
			ActionType type = channel(plan.contact());
			Draft draft = drafters.get(type).draft(plan.contact(), plan.jobs(), progress.events());
			if (proposals.add(type, plan.contact().id(), plan.jobs().stream().map(OutreachJob::id).toList(), draft, runId)) {
				added++;
			}
		}
		return added;
	}

	/** Why {@link #propose} wrote nothing, as a sentence for the user; empty if it is not clear. */
	public String whyNone(JobSource source) {
		List<OutreachJob> jobs = proposals.openJobs(minScore, source);
		if (jobs.isEmpty()) {
			return "There is no new job with at least " + minScore + " points to write about.";
		}
		return plan(jobs, contacts.findAllowed()).isEmpty()
				? "For " + jobs.size() + " good jobs I know nobody new whom I can reach by LinkedIn or email." : "";
	}

	/** Companies with a good job for which there is nobody to write to. */
	public List<String> companiesWithoutContact(int most) {
		List<OutreachJob> jobs = proposals.openJobs(minScore, null);
		Set<Long> planned = new HashSet<>();
		plan(jobs, contacts.findAllowed()).forEach(plan -> plan.jobs().forEach(job -> planned.add(job.id())));
		return jobs.stream().filter(job -> !planned.contains(job.id())).map(OutreachJob::company).distinct().limit(most).toList();
	}

	/** The best way to reach somebody; null if there is none. A guessed address is no way. */
	static ActionType channel(Contact contact) {
		if (Boolean.TRUE.equals(contact.connected()) && contact.linkedinUrl() != null) {
			return ActionType.LINKEDIN_MESSAGE;
		}
		if (contact.email() != null && contact.verified()) {
			return ActionType.EMAIL;
		}
		return (contact.linkedinUrl() != null) ? ActionType.LINKEDIN_INVITE : null;
	}

	/** In the order of the jobs, best first. */
	static List<Plan> plan(List<OutreachJob> jobs, List<Candidate> candidates) {
		Map<String, List<OutreachJob>> byCompany = new LinkedHashMap<>();
		jobs.forEach(job -> byCompany.computeIfAbsent(JobFingerprint.company(job.company()), key -> new ArrayList<>()).add(job));
		List<Plan> plans = new ArrayList<>();
		Set<Long> taken = new HashSet<>();
		byCompany.forEach((company, open) -> {
			List<Contact> known = candidates.stream()
				.map(Candidate::contact)
				.filter(contact -> channel(contact) != null)
				.filter(contact -> JobFingerprint.company(contact.company()).equals(company)
						|| open.stream().anyMatch(job -> contact.id().equals(job.authorId())))
				.toList();
			// Somebody who has never been written to comes first.
			List<Contact> free = new ArrayList<>(candidates.stream()
				.filter(candidate -> candidate.openActions() == 0 && known.contains(candidate.contact()))
				.sorted(Comparator.comparingInt(Candidate::allActions))
				.map(Candidate::contact)
				.filter(contact -> !taken.contains(contact.id()))
				.toList());
			if (known.size() == 1 && free.size() == 1) {
				plans.add(new Plan(free.getFirst(), List.copyOf(open)));
				taken.add(free.getFirst().id());
				return;
			}
			// Who posted a job is the right person for it, so these are given away first.
			Map<OutreachJob, Contact> chosen = new LinkedHashMap<>();
			for (OutreachJob job : open) {
				free.stream().filter(contact -> contact.id().equals(job.authorId())).findFirst().ifPresent(author -> {
					chosen.put(job, author);
					free.remove(author);
				});
			}
			for (OutreachJob job : open) {
				if (!chosen.containsKey(job) && !free.isEmpty()) {
					chosen.put(job, free.removeFirst());
				}
			}
			open.stream().filter(chosen::containsKey).forEach(job -> {
				plans.add(new Plan(chosen.get(job), List.of(job)));
				taken.add(chosen.get(job).id());
			});
		});
		plans.sort(Comparator.comparingInt((Plan plan) -> plan.jobs().getFirst().score()).reversed());
		return plans;
	}

}
