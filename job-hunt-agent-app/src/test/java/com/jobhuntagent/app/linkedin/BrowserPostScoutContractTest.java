package com.jobhuntagent.app.linkedin;

import java.util.List;

import com.jobhuntagent.app.outreach.Contacts;
import com.jobhuntagent.app.outreach.FakeWork;
import com.jobhuntagent.app.sweep.JobPostings;
import com.jobhuntagent.app.sweep.JobScore;
import com.jobhuntagent.domain.ScoredBy;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;

class BrowserPostScoutContractTest extends LinkedInPostScoutContractTest {

	@Autowired
	private Relevance relevance;

	@Autowired
	private LinkedInPosts posts;

	@Autowired
	private Contacts contacts;

	@Autowired
	private JobPostings jobs;

	@Override
	LinkedInPostScout scout(FakeLinkedIn linkedIn, String... answers) {
		return new BrowserPostScout(linkedIn.browser, FakeLinkedIn.SETTINGS,
				new PostReader(relevance, new FakeWork(answers).work, JsonMapper.shared()), posts, contacts, jobs,
				(job, events) -> new JobScore(9, List.of(), ScoredBy.RULES));
	}

}
