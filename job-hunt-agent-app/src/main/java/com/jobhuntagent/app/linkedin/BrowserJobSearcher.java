package com.jobhuntagent.app.linkedin;

import java.util.List;
import java.util.Optional;

import com.jobhuntagent.app.linkedin.LinkedInPages.Job;
import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.settings.RelevanceSettings;
import com.jobhuntagent.app.sweep.FoundJob;
import com.jobhuntagent.app.sweep.JobDetails;
import com.jobhuntagent.app.sweep.JobFingerprint;
import com.jobhuntagent.app.sweep.JobMatchScorer;
import com.jobhuntagent.app.sweep.JobPostings;
import com.jobhuntagent.domain.JobSource;
import com.jobhuntagent.domain.PosterType;

import org.springframework.stereotype.Component;

/** Uses the search for jobs and opens the few that fit. */
@Component
class BrowserJobSearcher implements LinkedInJobSearcher {

	private static final int MOST_OPENED = 2;

	private final RelevanceSettings settings;

	private final Relevance relevance;

	private final JobPostings jobs;

	private final JobMatchScorer scorer;

	BrowserJobSearcher(RelevanceSettings settings, Relevance relevance, JobPostings jobs, JobMatchScorer scorer) {
		this.settings = settings;
		this.relevance = relevance;
		this.jobs = jobs;
		this.scorer = scorer;
	}

	@Override
	public int search(LinkedInBrowser.Visit visit, String company, long runId, Progress progress)
			throws AgentStoppedException, InterruptedException {
		String html = visit.open(LinkedInPages.jobSearch(settings.stack().getFirst() + " \"" + company + "\""), LinkedInPages.JOB,
				"Looking for open roles at " + company + ".").html();
		// The search also shows jobs of others.
		List<Job> own = LinkedInPages.jobs(html)
			.stream()
			.filter(job -> JobFingerprint.company(job.company()).equals(JobFingerprint.company(company)))
			.filter(job -> relevance.fitsPlace(job.location()))
			.toList();
		int kept = 0;
		for (Job job : own.stream().limit(MOST_OPENED).toList()) {
			Optional<String> text = LinkedInPages.jobText(
					visit.open(job.url(), "#job-details, [class*=jobs-description]", "Reading \"" + job.title() + "\".").html());
			if (text.isEmpty() || !relevance.fitsStack(job.title() + "\n" + text.get())) {
				continue;
			}
			FoundJob found = new FoundJob(LinkedInBrowser.PLACE, job.id(), job.url(), job.title(), company, job.location(), null,
					text.get(), PosterType.COMPANY, null);
			long id = jobs.save(found, JobSource.TARGET_COMPANY, runId).id();
			// Easy Apply on LinkedIn is not automated, so the user applies.
			jobs.saveDetails(id, new JobDetails(text.get(), false, null));
			jobs.saveScore(id, scorer.score(found, progress.events()));
			kept++;
		}
		progress.found(own.size(), kept);
		progress.events().say(kept + " open roles that fit at " + company + ".");
		return kept;
	}

}
