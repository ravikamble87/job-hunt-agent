package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.AgentRuns.AgentRun;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.run.AgentRuns;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.settings.PortalSettings;
import com.jobhuntagent.domain.ApplyMethod;
import com.jobhuntagent.domain.JobDecision;
import com.jobhuntagent.domain.AgentType;
import com.jobhuntagent.domain.AgentRunStatus;
import com.jobhuntagent.domain.PosterType;
import com.jobhuntagent.domain.ScoredBy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;

// Not @Transactional: the searches run on threads of their own.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class PortalSearchTest {

	private final JdbcClient jdbcClient;

	private final AgentRuns runs;

	private final JobPostings postings;

	private final ApplyActions actions;

	private final Clock clock;

	private final RuleJobScorer scorer = new RuleJobScorer(JobMatchScorerContractTest.SETTINGS, JobMatchScorerContractTest.SKILLS);

	private final AtomicInteger pauses = new AtomicInteger();

	private PortalSearch.Pause pause = length -> {
	};

	/** In place of the model. */
	private JobMatchScorer slowScorer = scorer;

	private PortalSearch.Goal goal = new PortalSearch.Goal(8, 10);

	private PortalSearch search;

	@Autowired
	PortalSearchTest(JdbcClient jdbcClient, AgentRuns runs, JobPostings postings, ApplyActions actions, Clock clock) {
		this.jdbcClient = jdbcClient;
		this.runs = runs;
		this.postings = postings;
		this.actions = actions;
		this.clock = clock;
	}

	@BeforeEach
	@AfterEach
	void clean() {
		if (search != null) {
			search.stop();
		}
		jdbcClient.sql("DELETE FROM agent_run").update();
		jdbcClient.sql("TRUNCATE action, job_posting CASCADE").update();
	}

	@Test
	void theBestJobsAreOpenedFirstAndOnlyOnce() throws Exception {
		FakeAgent alpha = new FakeAgent("alpha", job("alpha", "1", "Sales Executive"), job("alpha", "2", "Java Lead"),
				job("alpha", "3", "Java Banking Lead"), job("alpha", "4", "Java Lead for Kafka"));
		start(2, alpha);

		AgentRun run = finished("alpha");
		assertThat(run).extracting(AgentRun::status, AgentRun::jobsFound, AgentRun::jobsNew, AgentRun::jobsRead)
			.containsExactly(AgentRunStatus.DONE, 4, 4, 2);
		assertThat(alpha.read).containsExactly("3", "4");
		// Before the second search text, and before each of the two pages.
		assertThat(pauses).hasValue(3);

		search.start();
		run = finished("alpha");
		assertThat(run).extracting(AgentRun::jobsNew, AgentRun::jobsRead).containsExactly(0, 1);
		assertThat(alpha.read).containsExactly("3", "4", "2");
	}

	@Test
	void theResultIsStoredForThePage() throws Exception {
		start(5, new FakeAgent("alpha", job("alpha", "1", "Sales Executive"), job("alpha", "2", "Java Lead")));
		finished("alpha");
		start(5, new FakeAgent("alpha", job("alpha", "2", "Java Lead")));
		finished("alpha");

		List<JobView> jobs = postings.findSeenSince(clock.instant().minus(Duration.ofHours(1)));

		assertThat(jobs).extracting(JobView::title).containsExactly("Java Lead", "Sales Executive");
		assertThat(jobs.getFirst().read()).isTrue();
		assertThat(jobs.getFirst().applyHere()).isTrue();
		// From the full description, also after the shorter list was seen again.
		assertThat(jobs.getFirst().score()).isEqualTo(6);
		assertThat(jobs.getFirst().reasons()).contains("+2 domain: Banking");
		assertThat(jobs.getLast().read()).isFalse();
		assertThat(jobs.getLast().applyHere()).isNull();
	}

	@Test
	void aStoppedPortalDoesNotStopTheOthers() throws Exception {
		FakeAgent alpha = new FakeAgent("alpha");
		alpha.stopped = "The site asks whether you are a human.";
		FakeAgent beta = new FakeAgent("beta");
		beta.broken = true;
		start(5, alpha, beta, new FakeAgent("gamma", job("gamma", "1", "Java Lead")));

		assertThat(finished("alpha")).extracting(AgentRun::status, AgentRun::message)
			.containsExactly(AgentRunStatus.STOPPED, "The site asks whether you are a human.");
		assertThat(finished("beta").status()).isEqualTo(AgentRunStatus.FAILED);
		assertThat(finished("gamma").status()).isEqualTo(AgentRunStatus.DONE);
		assertThat(runs.findEvents(finished("alpha").id(), 0)).last()
			.extracting(AgentRuns.Event::message)
			.isEqualTo("The site asks whether you are a human.");
	}

	@Test
	void whatWasFoundBeforeARefusalIsKept() throws Exception {
		FakeAgent alpha = new FakeAgent("alpha", job("alpha", "1", "Java Lead"));
		alpha.stoppedAtSecond = "The site refused the visit (403).";
		start(5, alpha);

		AgentRun run = finished("alpha");
		assertThat(run.status()).isEqualTo(AgentRunStatus.STOPPED);
		assertThat(run.message()).contains("403", "kept the 1 jobs");
		assertThat(run).extracting(AgentRun::jobsFound, AgentRun::jobsRead).containsExactly(1, 0);
		assertThat(alpha.read).isEmpty();

		alpha.stoppedAtSecond = null;
		search.start();
		finished("alpha");
		assertThat(alpha.read).containsExactly("1");
	}

	@Test
	void aTitleThatMayBeSoftwareIsOpenedAfterTheClearOnes() throws Exception {
		FakeAgent alpha = new FakeAgent("alpha", job("alpha", "1", "Technical Lead"), job("alpha", "2", "Sales Lead"),
				job("alpha", "3", "Software Tester"), job("alpha", "4", "Java Lead"));
		start(10, alpha);
		finished("alpha");

		assertThat(alpha.read).containsExactly("4", "1");
	}

	@Test
	void severalUnreadablePagesAreAReasonToStop() throws Exception {
		FakeAgent alpha = new FakeAgent("alpha", job("alpha", "1", "Java Lead"), job("alpha", "2", "Java Lead"),
				job("alpha", "3", "Java Lead"), job("alpha", "4", "Java Lead"));
		alpha.unreadable = true;
		start(10, alpha);

		assertThat(finished("alpha").status()).isEqualTo(AgentRunStatus.STOPPED);
		assertThat(alpha.read).hasSize(3);
	}

	@Test
	void onlyTheTwoBestJobsOfACompanyAreOpened() throws Exception {
		FakeAgent alpha = new FakeAgent("alpha", jobAt("Globex", "1", "Java Lead"), jobAt("Globex", "2", "Java Banking Lead"),
				jobAt("GLOBEX", "3", "Java Lead for Kafka"), jobAt("Initech", "4", "Java Lead"));
		start(10, alpha);
		finished("alpha");
		assertThat(alpha.read).containsExactly("2", "3", "4");

		// Those opened earlier count as well.
		search.start();
		finished("alpha");
		assertThat(alpha.read).hasSize(3);
	}

	@Test
	void theNextPageDoesNotWaitForTheModel() throws Exception {
		CountDownLatch secondPageOpened = new CountDownLatch(1);
		slowScorer = (job, events) -> {
			assertThat(secondPageOpened.await(5, TimeUnit.SECONDS)).isTrue();
			return new JobScore(9, List.of("From the model"), ScoredBy.MODEL);
		};
		FakeAgent alpha = new FakeAgent("alpha", job("alpha", "1", "Java Lead"), job("alpha", "2", "Java Lead"));
		alpha.onRead = () -> {
			if (alpha.read.size() == 2) {
				secondPageOpened.countDown();
			}
		};
		start(5, alpha);

		assertThat(finished("alpha").status()).isEqualTo(AgentRunStatus.DONE);
		assertThat(postings.findSeenSince(clock.instant().minus(Duration.ofHours(1)))).extracting(JobView::score)
			.containsExactly(9, 9);
	}

	@Test
	void thePageCanTellHowLongAPauseTakes() throws Exception {
		CountDownLatch pausing = new CountDownLatch(1);
		CountDownLatch goOn = new CountDownLatch(1);
		pause = length -> {
			if (pauses.get() == 2) {
				pausing.countDown();
				goOn.await();
			}
		};
		start(5, new FakeAgent("alpha", job("alpha", "1", "Java Lead")));
		assertThat(pausing.await(5, TimeUnit.SECONDS)).isTrue();

		AgentRun run = runs.findLatest(clock.instant().minus(Duration.ofHours(1))).getFirst();
		assertThat(run).extracting(AgentRun::jobsToRead, AgentRun::jobsRead).containsExactly(1, 0);
		assertThat(run.activity()).startsWith("Waiting before the next page");
		assertThat(run.activityUntil()).isAfter(run.startedAt());

		goOn.countDown();
		assertThat(finished("alpha")).extracting(AgentRun::activity, AgentRun::activityUntil).containsOnlyNulls();
	}

	@Test
	void aSearchEndsWhenItHasFoundEnoughGoodJobs() throws Exception {
		goal = new PortalSearch.Goal(6, 2);
		FakeAgent alpha = new FakeAgent("alpha", job("alpha", "1", "Java Lead"), job("alpha", "2", "Java Lead"),
				job("alpha", "3", "Java Lead"), job("alpha", "4", "Java Lead"));
		start(10, alpha);

		assertThat(finished("alpha")).extracting(AgentRun::status, AgentRun::jobsRead)
			.containsExactly(AgentRunStatus.DONE, 2);
	}

	@Test
	void theUserCanStopASearch() throws Exception {
		CountDownLatch pausing = new CountDownLatch(1);
		pause = length -> {
			if (pauses.get() == 3) {
				pausing.countDown();
				new CountDownLatch(1).await();
			}
		};
		FakeAgent alpha = new FakeAgent("alpha", job("alpha", "1", "Java Lead"), job("alpha", "2", "Java Lead"));
		start(5, alpha);
		assertThat(pausing.await(5, TimeUnit.SECONDS)).isTrue();

		search.stopAll("You stopped the search.");

		assertThat(finished("alpha")).extracting(AgentRun::status, AgentRun::message, AgentRun::jobsRead)
			.containsExactly(AgentRunStatus.STOPPED, "You stopped the search.", 1);
		pause = length -> {
		};
		assertThat(search.start()).containsExactly("alpha");
		assertThat(finished("alpha").status()).isEqualTo(AgentRunStatus.DONE);
	}

	@Test
	void aDecisionSurvivesTheNextSearch() throws Exception {
		start(5, new FakeAgent("alpha", job("alpha", "1", "Java Lead")));
		finished("alpha");
		Instant hourAgo = clock.instant().minus(Duration.ofHours(1));
		long id = postings.findSeenSince(hourAgo).getFirst().id();

		assertThat(actions.decide(id, JobDecision.CHOSEN)).isTrue();
		search.start();
		finished("alpha");
		assertThat(postings.findSeenSince(hourAgo).getFirst().decision()).isEqualTo(JobDecision.CHOSEN);

		actions.decide(id, null);
		assertThat(postings.findSeenSince(hourAgo).getFirst().decision()).isNull();
		assertThat(actions.decide(-1, JobDecision.CHOSEN)).isFalse();
	}

	@Test
	void aPortalIsNeverSearchedTwiceAtOnce() throws Exception {
		FakeAgent alpha = new FakeAgent("alpha", job("alpha", "1", "Java Lead"));
		alpha.gate = new CountDownLatch(1);
		assertThat(start(5, alpha)).containsExactly("alpha");
		assertThat(search.start()).isEmpty();

		alpha.gate.countDown();
		finished("alpha");
		assertThat(search.start()).containsExactly("alpha");
		finished("alpha");
	}

	@Test
	void onlyKnownAndEnabledPortalsAreSearched() {
		search = search(List.of(portal("alpha", true, 5), portal("beta", false, 5), portal("gamma", true, 5)),
				new FakeAgent("alpha"), new FakeAgent("beta"));

		assertThat(search.searchable()).extracting(PortalSettings::name).containsExactly("alpha");
	}

	@Test
	void aSearchThatWasCutOffIsClosedAtTheNextStart() {
		runs.start("alpha", AgentType.PORTAL_SEARCH, null);
		runs.closeAbandoned();

		assertThat(runs.start("alpha", AgentType.PORTAL_SEARCH, null)).isPresent();
	}

	@ParameterizedTest
	@CsvSource({ "ck_agent_run_status, com.jobhuntagent.domain.AgentRunStatus",
			"ck_agent_run_agent, com.jobhuntagent.domain.AgentType",
			"ck_run_event_kind, com.jobhuntagent.domain.RunEventKind" })
	void valuesInTheDatabaseMatchTheJavaEnums(String constraint, Class<? extends Enum<?>> type) {
		String definition = jdbcClient.sql("SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = :name"
				+ " AND connamespace = current_schema()::regnamespace").param("name", constraint).query(String.class).single();

		assertThat(Pattern.compile("'([^']+)'").matcher(definition).results().map((MatchResult match) -> match.group(1)))
			.containsExactlyInAnyOrderElementsOf(Arrays.stream(type.getEnumConstants()).map(Enum::name).toList());
	}

	private List<String> start(int maxJobsRead, FakeAgent... agents) {
		search = search(Arrays.stream(agents).map(agent -> portal(agent.portal(), true, maxJobsRead)).toList(), agents);
		return search.start();
	}

	private PortalSearch search(List<PortalSettings> portals, FakeAgent... agents) {
		PortalBrowser browser = new PortalBrowser() {

			@Override
			public PortalTab openTab(String portalUrl) {
				return Mockito.mock(PortalTab.class);
			}

			@Override
			public ApplyTab openTabToApply(String portalUrl) {
				throw new AssertionError("Searching must not be able to click");
			}

		};
		return new PortalSearch(List.of(agents), browser, runs, postings, scorer, slowScorer, portals, 2, goal,
				clock, length -> {
					pauses.incrementAndGet();
					pause.sleep(length);
				});
	}

	private AgentRun finished(String portal) throws InterruptedException {
		Instant giveUp = Instant.now().plusSeconds(10);
		while (Instant.now().isBefore(giveUp)) {
			for (AgentRun run : runs.findLatest(clock.instant().minus(Duration.ofHours(1)))) {
				if (run.portal().equals(portal) && run.status() != AgentRunStatus.RUNNING) {
					return run;
				}
			}
			Thread.sleep(20);
		}
		throw new AssertionError(portal + " did not finish");
	}

	private static PortalSettings portal(String name, boolean enabled, int maxJobsRead) {
		return new PortalSettings(name, "https://" + name + ".example.com", enabled, List.of(ApplyMethod.QUICK),
				List.of("first", "second"), 10, 1, 2, maxJobsRead, null, "a[href*='/job']", null, null);
	}

	private static FoundJob job(String portal, String id, String title) {
		return new FoundJob(portal, id, "https://example.com/" + id, title, "Globex " + id, "Pune", null, "",
				PosterType.UNKNOWN, null);
	}

	private static FoundJob jobAt(String company, String id, String title) {
		return new FoundJob("alpha", id, "https://example.com/" + id, title, company, "Pune", null, "",
				PosterType.UNKNOWN, null);
	}

	/** Has the same jobs for every search text. */
	private static class FakeAgent implements PortalJobSearchAgent {

		private final String name;

		private final List<FoundJob> jobs;

		private final List<String> read = Collections.synchronizedList(new ArrayList<>());

		private volatile CountDownLatch gate = new CountDownLatch(0);

		private Runnable onRead = () -> {
		};

		private String stopped;

		private volatile String stoppedAtSecond;

		private boolean broken;

		private boolean unreadable;

		FakeAgent(String name, FoundJob... jobs) {
			this.name = name;
			this.jobs = List.of(jobs);
		}

		@Override
		public String portal() {
			return name;
		}

		@Override
		public List<FoundJob> search(PortalTab tab, String portalUrl, String query)
				throws AgentStoppedException, InterruptedException {
			gate.await();
			if (stopped != null) {
				throw new AgentStoppedException(stopped);
			}
			if (stoppedAtSecond != null && query.equals("second")) {
				throw new AgentStoppedException(stoppedAtSecond);
			}
			if (broken) {
				throw new IllegalStateException("broken");
			}
			return jobs;
		}

		@Override
		public Optional<JobDetails> read(PortalTab tab, FoundJob job) {
			read.add(job.externalId());
			onRead.run();
			return unreadable ? Optional.empty()
					: Optional.of(new JobDetails("Java in banking", true, ApplyMethod.QUICK));
		}

	}

}
