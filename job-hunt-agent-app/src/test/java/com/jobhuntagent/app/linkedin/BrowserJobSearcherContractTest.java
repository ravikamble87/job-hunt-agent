package com.jobhuntagent.app.linkedin;

import java.util.List;

import com.jobhuntagent.app.settings.RelevanceSettings;
import com.jobhuntagent.app.sweep.JobPostings;
import com.jobhuntagent.app.sweep.JobScore;
import com.jobhuntagent.domain.JobSource;
import com.jobhuntagent.domain.ScoredBy;
import com.jobhuntagent.domain.WorkMode;
import org.mockito.Mockito;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

class BrowserJobSearcherContractTest extends LinkedInJobSearcherContractTest {

	@Override
	LinkedInJobSearcher searcher() {
		RelevanceSettings settings = new RelevanceSettings(List.of("Java"), List.of("Pune"), List.of(WorkMode.HYBRID));
		JobPostings jobs = Mockito.mock(JobPostings.class);
		Mockito.when(jobs.save(any(), eq(JobSource.TARGET_COMPANY), eq(1L))).thenAnswer(call -> {
			saved.add(call.getArgument(0));
			return new JobPostings.Saved(1, true, false);
		});
		return new BrowserJobSearcher(settings, new Relevance(settings), jobs,
				(job, events) -> new JobScore(9, List.of(), ScoredBy.RULES));
	}

}
