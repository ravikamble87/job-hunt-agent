package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentRuns.AgentRun;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.run.AgentRuns;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.answers.ScreeningAnswers;
import com.jobhuntagent.app.answers.ScreeningAnswers.Answer;
import com.jobhuntagent.app.answers.ScreeningQuestion;
import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.domain.ApplyMethod;
import com.jobhuntagent.domain.ApplyMode;
import com.jobhuntagent.domain.ClaimStatus;
import com.jobhuntagent.domain.JobDecision;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.AgentRunStatus;
import com.jobhuntagent.domain.PosterType;
import com.jobhuntagent.domain.ScoredBy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

// Not @Transactional: the work is done on threads of its own.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PortalApplyTest {

	private final JdbcClient jdbcClient;

	private final AgentRuns runs;

	private final JobPostings postings;

	private final ApplicationClaims claims;

	private final DailyCaps caps;

	private final ScreeningAnswers answers;

	private final Clock clock;

	private final FakeApplier applier = new FakeApplier();

	private final AppliedElsewhere elsewhere = Mockito.mock(AppliedElsewhere.class);

	private final AtomicInteger tabs = new AtomicInteger();

	private final TrackerCopy trackerCopy = Mockito.mock(TrackerCopy.class);

	private PortalApply apply;

	@Autowired
	PortalApplyTest(JdbcClient jdbcClient, AgentRuns runs, JobPostings postings, ApplicationClaims claims, DailyCaps caps,
			ScreeningAnswers answers, Clock clock) {
		this.jdbcClient = jdbcClient;
		this.runs = runs;
		this.postings = postings;
		this.claims = claims;
		this.caps = caps;
		this.answers = answers;
		this.clock = clock;
	}

	@BeforeEach
	@AfterEach
	void clean() throws InterruptedException {
		if (apply != null) {
			apply.close();
		}
		for (String table : List.of("agent_run", "application_claim", "job_posting", "daily_counter")) {
			jdbcClient.sql("DELETE FROM " + table).update();
		}
	}

	@Test
	void theBestTickedJobGoesFirstAndTheLimitHolds() throws Exception {
		job("1", 8, JobDecision.CHOSEN);
		job("2", 9, JobDecision.CHOSEN);
		job("3", 10, null);
		job("4", 7, JobDecision.CHOSEN);
		job("5", 9, JobDecision.REJECTED);

		start(1);

		assertThat(finished()).extracting(AgentRun::status, AgentRun::message)
			.containsExactly(AgentRunStatus.DONE, "1 sent, 0 left to you.");
		assertThat(applier.submitted).containsExactly("2");
		assertThat(view("2").claimStatus()).isEqualTo(ClaimStatus.APPLIED);
		assertThat(view("1").claimStatus()).isNull();
		Mockito.verify(trackerCopy).writeAfterRun(Mockito.any());

		assertThat(apply.leftToday()).isZero();
		apply.start();
		assertThat(finished().message()).contains("limit");
		assertThat(applier.submitted).hasSize(1);
		assertThat(tabs).hasValue(1);
	}

	@Test
	void aJobThatNeedsTheUserUsesNoPlace() throws Exception {
		job("1", 9, JobDecision.CHOSEN);
		job("2", 9, JobDecision.CHOSEN);
		job("3", 8, JobDecision.CHOSEN);
		applier.results.put("2", new PortalApplier.LeftToUser("It asks: \"Why?\""));
		applier.preparations.put("1", new PortalApplier.LeftToUser("On the company site."));

		start(1);

		assertThat(finished().message()).isEqualTo("1 sent, 2 left to you.");
		assertThat(view("2").manualReason()).isEqualTo("It asks: \"Why?\"");
		assertThat(view("2").claimStatus()).isNull();
		assertThat(view("1").manualReason()).isEqualTo("On the company site.");
		assertThat(view("3").claimStatus()).isEqualTo(ClaimStatus.APPLIED);
		assertThat(postings.findToApply("alpha", 8)).isEmpty();

		// Ticking it again is a new try.
		postings.decide(view("2").id(), JobDecision.CHOSEN);
		assertThat(postings.findToApply("alpha", 8)).hasSize(1);
	}

	@Test
	void anUnclearResultStopsThePortalAndIsNeverTriedAgain() throws Exception {
		job("1", 9, JobDecision.CHOSEN);
		job("2", 8, JobDecision.CHOSEN);
		applier.results.put("1", new PortalApplier.Unclear("No answer."));

		start(5);

		assertThat(finished()).satisfies(run -> {
			assertThat(run.status()).isEqualTo(AgentRunStatus.STOPPED);
			assertThat(run.message()).contains("not sure");
		});
		assertThat(view("1").claimStatus()).isEqualTo(ClaimStatus.UNCONFIRMED);
		assertThat(postings.findToApply("alpha", 8)).extracting(JobPostings.JobToApply::title).containsExactly("Lead 2");
		assertThat(apply.leftToday()).isEqualTo(4);

		JobPostings.Origin origin = postings.findOrigin(view("1").id()).orElseThrow();
		claims.settle(view("1").id(), origin.portal(), origin.fingerprint(), true);
		assertThat(view("1").claimStatus()).isEqualTo(ClaimStatus.APPLIED);
		// A confirmed application cannot be taken back.
		claims.settle(view("1").id(), origin.portal(), origin.fingerprint(), false);
		assertThat(view("1").claimStatus()).isEqualTo(ClaimStatus.APPLIED);
	}

	@Test
	void anyErrorAfterTheClickKeepsTheClaim() throws Exception {
		job("1", 9, JobDecision.CHOSEN);
		applier.duringSubmit = () -> {
			throw new IllegalStateException("broken");
		};

		start(5);

		assertThat(finished().status()).isEqualTo(AgentRunStatus.FAILED);
		Mockito.verifyNoInteractions(trackerCopy);
		assertThat(view("1").claimStatus()).isEqualTo(ClaimStatus.UNCONFIRMED);
	}

	@Test
	void anErrorBeforeTheClickClaimsNothing() throws Exception {
		job("1", 9, JobDecision.CHOSEN);
		applier.stopped = "You are not signed in.";

		start(5);

		assertThat(finished()).extracting(AgentRun::status, AgentRun::message)
			.containsExactly(AgentRunStatus.STOPPED, "You are not signed in.");
		assertThat(view("1").claimStatus()).isNull();
		assertThat(apply.leftToday()).isEqualTo(5);
	}

	@Test
	void withoutTheListsOfEarlierApplicationsNothingIsSent() throws Exception {
		job("1", 9, JobDecision.CHOSEN);
		Mockito.when(elsewhere.remember()).thenThrow(new IllegalStateException("broken"));

		start(5);

		assertThat(finished().status()).isEqualTo(AgentRunStatus.STOPPED);
		assertThat(tabs).hasValue(0);
	}

	@Test
	void theStopButtonLetsTheCurrentJobFinish() throws Exception {
		job("1", 9, JobDecision.CHOSEN);
		job("2", 8, JobDecision.CHOSEN);
		CountDownLatch submitting = new CountDownLatch(1);
		CountDownLatch goOn = new CountDownLatch(1);
		applier.duringSubmit = () -> {
			submitting.countDown();
			await(goOn);
		};

		start(5);
		assertThat(submitting.await(5, TimeUnit.SECONDS)).isTrue();
		// Nobody may search there meanwhile.
		assertThat(runs.start("alpha", AgentType.PORTAL_SEARCH, null)).isEmpty();
		apply.stopAll();
		goOn.countDown();

		assertThat(finished().message()).isEqualTo("1 sent, 0 left to you.");
		assertThat(view("1").claimStatus()).isEqualTo(ClaimStatus.APPLIED);
		assertThat(view("2").claimStatus()).isNull();
	}

	@Test
	void aLinkLeadsToItsPosting() {
		long id = postings.save(new FoundJob("alpha", "240726031", "https://www.alpha.example.com/job-listings-lead-240726031",
				"Lead", "Globex", "Kolkata, Pune", null, "", PosterType.UNKNOWN, null)).id();

		for (String link : List.of("https://www.alpha.example.com/job-listings-240726031",
				"https://alpha.example.com/x?id=240726031&from=mail")) {
			assertThat(postings.findByLink(link)).extracting(JobPostings.Match::id).containsExactly(id);
		}
		for (String link : List.of("", "https://alpha.example.com/job-2407260319", "https://alpha.example.com/job-1",
				"https://other.example.com/job-240726031")) {
			assertThat(postings.findByLink(link)).as(link).isEmpty();
		}
	}

	@Test
	void theExportHasTheChosenJobsWithTheirApplication() throws Exception {
		job("1", 9, JobDecision.CHOSEN);
		job("2", 10, null);
		job("3", 7, null);
		start(5);
		finished();

		assertThat(postings.findForExport(List.of(view("1").id(), view("2").id())))
			.extracting(JobExportRow::title, JobExportRow::claimStatus, JobExportRow::appliedOn)
			.containsExactly(tuple("Lead 2", null, null),
					tuple("Lead 1", ClaimStatus.APPLIED, BusinessTime.dateOf(clock.instant())));
		assertThat(postings.findAllForExport()).hasSize(3);
	}

	@Test
	void withoutTicksNothingStarts() {
		job("1", 9, null);
		assertThat(start(5)).isEmpty();
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await();
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	private List<String> start(int limit) {
		PortalBrowser browser = new PortalBrowser() {

			@Override
			public PortalTab openTab(String portalUrl) {
				throw new UnsupportedOperationException();
			}

			@Override
			public ApplyTab openTabToApply(String portalUrl) {
				tabs.incrementAndGet();
				return Mockito.mock(ApplyTab.class);
			}

		};
		apply = new PortalApply(List.of(applier), browser, runs, postings, claims, caps, elsewhere, answers, trackerCopy,
				List.of(new PortalSettings("alpha", "https://alpha.example.com", true, List.of(ApplyMethod.QUICK),
						List.of("java"), limit, 1, 2, 5, null)),
				new JobHuntSettings.Apply(ApplyMode.APPROVE_FIRST, 8, 10, 100, 10), clock, (stop, length) -> stop.getCount() == 0);
		return apply.start();
	}

	private void job(String id, int score, JobDecision decision) {
		long postingId = postings.save(new FoundJob("alpha", id, "https://alpha.example.com/" + id, "Lead " + id,
				"Globex " + id, "Pune", null, "", PosterType.UNKNOWN, null)).id();
		postings.saveScore(postingId, new JobScore(score, List.of(), ScoredBy.RULES));
		postings.decide(postingId, decision);
	}

	private JobView view(String id) {
		return postings.findSeenSince(clock.instant().minus(Duration.ofHours(1)))
			.stream()
			.filter(job -> job.title().equals("Lead " + id))
			.findFirst()
			.orElseThrow();
	}

	private AgentRun finished() throws InterruptedException {
		Instant giveUp = Instant.now().plusSeconds(10);
		while (Instant.now().isBefore(giveUp)) {
			for (AgentRun run : runs.findLatest(clock.instant().minus(Duration.ofHours(1)))) {
				if (run.agent() == AgentType.OUTREACH_SENDER && run.status() != AgentRunStatus.RUNNING) {
					return run;
				}
			}
			Thread.sleep(20);
		}
		throw new AssertionError("It did not finish");
	}

	private static class FakeApplier implements PortalApplier {

		private final List<String> submitted = Collections.synchronizedList(new ArrayList<>());

		private final Map<String, Preparation> preparations = new HashMap<>();

		private final Map<String, Result> results = new HashMap<>();

		private Runnable duringSubmit = () -> {
		};

		private String stopped;

		@Override
		public String portal() {
			return "alpha";
		}

		@Override
		public Preparation prepare(ApplyTab tab, String url) throws AgentStoppedException {
			if (stopped != null) {
				throw new AgentStoppedException(stopped);
			}
			return preparations.getOrDefault(id(url), new Ready());
		}

		@Override
		public Result submit(ApplyTab tab, String url, Function<ScreeningQuestion, Answer> answers, RunEvents events) {
			submitted.add(id(url));
			duringSubmit.run();
			return results.getOrDefault(id(url), new Applied());
		}

		private static String id(String url) {
			return url.substring(url.lastIndexOf('/') + 1);
		}

	}

}
