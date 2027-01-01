package com.jobhuntagent.app.linkedin;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import com.jobhuntagent.app.company.TargetCompanies;
import com.jobhuntagent.app.company.TargetCompanyResearcher;
import com.jobhuntagent.app.outreach.OutreachPlanner;
import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.AgentRuns;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.run.PhaseWork;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.domain.AgentRunStatus;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.JobSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class LinkedInPhasesTest {

	private final AgentRuns runs = Mockito.mock(AgentRuns.class);

	private final AgentRunner runner = new AgentRunner(runs, Clock.systemUTC());

	private final LinkedInPostScout scout = Mockito.mock(LinkedInPostScout.class);

	private final TargetCompanyResearcher researcher = Mockito.mock(TargetCompanyResearcher.class);

	private final TargetCompanies companies = Mockito.mock(TargetCompanies.class);

	private final LinkedInJobSearcher jobSearcher = Mockito.mock(LinkedInJobSearcher.class);

	private final LinkedInContactFinder contactFinder = Mockito.mock(LinkedInContactFinder.class);

	private final OutreachPlanner planner = Mockito.mock(OutreachPlanner.class);

	private final FakeLinkedIn linkedIn = new FakeLinkedIn();

	private final PhaseWork.Context context = new PhaseWork.Context(7, LocalDate.of(2026, 12, 18), Instant.now().plusSeconds(60));

	@BeforeEach
	void everythingWorks() throws Exception {
		given(runs.start(anyString(), any(), any())).willReturn(Optional.of(1L));
		given(runs.events(anyLong())).willReturn(Mockito.mock(RunEvents.class));
		given(companies.dueOnLinkedIn(anyInt())).willReturn(List.of("Globex", "Initech"));
		given(planner.companiesWithoutContact(anyInt())).willReturn(List.of("Umbrella"));
		given(planner.whyNone(any())).willReturn("I know nobody.");
	}

	@Test
	void postsAreFoundAndThenWrittenAbout() throws Exception {
		given(scout.scout(eq(7L), any())).willReturn(3);
		given(planner.propose(eq(5), eq(JobSource.LINKEDIN_POST), eq(7L), any())).willReturn(2);

		assertThat(postsPhase(linkedIn.browser).run(context))
			.isEqualTo(PhaseWork.Result.complete("I found 3 new hiring posts. I wrote 2 messages for you to check."));
		verify(runs).start("linkedin", AgentType.LINKEDIN_POST_SCOUT, 7L);
	}

	@Test
	void afterAWarningTheSavedPostsAreStillWrittenAbout() throws Exception {
		given(scout.scout(anyLong(), any())).willThrow(new AgentStoppedException("LinkedIn wants you to sign in."));

		PhaseWork.Result result = postsPhase(linkedIn.browser).run(context);

		assertThat(result.complete()).isFalse();
		assertThat(result.message()).contains("sign in", "0 messages", "I know nobody.");
	}

	@Test
	void withoutLinkedInNobodyGoesThere() throws Exception {
		LinkedInBrowser off = new LinkedInBrowser(linkedIn, FakeLinkedIn.SETTINGS, false, length -> {
		});

		assertThat(postsPhase(off).run(context).complete()).isTrue();
		PhaseWork.Result result = companiesPhase(off).run(context);
		assertThat(result.complete()).isTrue();
		assertThat(result.message()).endsWith("I wrote 0 messages for you to check. I know nobody. LinkedIn, where I look for people, is switched off.");

		verify(researcher).research(eq(7L), any());
		verify(runs, never()).start(eq("linkedin"), any(), any());
	}

	/** People are looked for where there is a job without a contact, and where there is no job. */
	@Test
	void companiesThenRolesThenPeople() throws Exception {
		given(jobSearcher.search(any(), eq("Globex"), anyLong(), any())).willReturn(2);

		assertThat(companiesPhase(linkedIn.browser).run(context).complete()).isTrue();

		verify(contactFinder).find(any(), eq("Umbrella"), any());
		verify(contactFinder).find(any(), eq("Initech"), any());
		verify(contactFinder, never()).find(any(), eq("Globex"), any());
		verify(companies).checkedOnLinkedIn("Globex");
		verify(companies).checkedOnLinkedIn("Initech");
	}

	@Test
	void afterAWarningThereIsNoSecondVisit() throws Exception {
		given(jobSearcher.search(any(), anyString(), anyLong(), any())).willThrow(new AgentStoppedException("Are you a human?"));

		assertThat(companiesPhase(linkedIn.browser).run(context).complete()).isFalse();

		Mockito.verifyNoInteractions(contactFinder);
		verify(companies, never()).checkedOnLinkedIn(any());
	}

	@Test
	void theResearchIsDoneOncePerRun() throws Exception {
		given(runs.findOfRun(7)).willReturn(List.of(new AgentRuns.AgentRun(1, 7L, "web", AgentType.COMPANY_RESEARCH, AgentRunStatus.DONE,
				null, 0, 0, 0, 0, null, null, Instant.now(), Instant.now())));

		companiesPhase(linkedIn.browser).run(context);

		Mockito.verifyNoInteractions(researcher);
	}

	private LinkedInPostsPhase postsPhase(LinkedInBrowser browser) {
		return new LinkedInPostsPhase(runner, browser, scout, planner, FakeLinkedIn.SETTINGS);
	}

	private TargetCompaniesPhase companiesPhase(LinkedInBrowser browser) {
		return new TargetCompaniesPhase(runner, runs, researcher, companies, browser, jobSearcher, contactFinder, planner,
				FakeLinkedIn.SETTINGS);
	}

}
