package com.jobhuntagent.app.outreach;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.outreach.Contacts.Candidate;
import com.jobhuntagent.app.outreach.OutreachPlanner.Plan;
import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.JobHuntSettings;
import com.jobhuntagent.app.sweep.FoundJob;
import com.jobhuntagent.app.sweep.JobPostings;
import com.jobhuntagent.app.sweep.JobScore;
import com.jobhuntagent.domain.ActionType;
import com.jobhuntagent.domain.ContactSource;
import com.jobhuntagent.domain.JobSource;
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

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class OutreachPlannerTest {

	private final JdbcClient jdbcClient;

	private final Proposals proposals;

	private final Contacts contacts;

	private final JobPostings postings;

	private final JobHuntSettings settings;

	private final AgentRunner.Progress progress = Mockito.mock(AgentRunner.Progress.class);

	private OutreachPlanner planner;

	@Autowired
	OutreachPlannerTest(JdbcClient jdbcClient, Proposals proposals, Contacts contacts, JobPostings postings,
			JobHuntSettings settings) {
		this.jdbcClient = jdbcClient;
		this.proposals = proposals;
		this.contacts = contacts;
		this.postings = postings;
		this.settings = settings;
	}

	@BeforeEach
	void setUp() {
		clean();
		Mockito.when(progress.events()).thenReturn(Mockito.mock(RunEvents.class));
		planner = new OutreachPlanner(proposals, contacts,
				Arrays.stream(ActionType.values()).filter(type -> type != ActionType.APPLY).map(OutreachPlannerTest::drafter).toList(), settings);
	}

	@AfterEach
	void clean() {
		jdbcClient.sql("TRUNCATE action, contact, linkedin_post, job_posting CASCADE").update();
	}

	@Test
	void twoJobsAtACompanyGetTwoContacts() throws Exception {
		job("1", "Lead", "Globex", 9);
		job("2", "Architect", "Globex Pvt. Ltd.", 8);
		person("kim", "Globex", null);
		person("lee", "Globex", true);

		assertThat(planner.propose(5, null, null, progress)).isEqualTo(2);

		assertThat(drafts()).extracting(Row::type, Row::text)
			.containsExactlyInAnyOrder(tuple("LINKEDIN_INVITE", "kim: Lead"), tuple("LINKEDIN_MESSAGE", "lee: Architect"));
	}

	@Test
	void theOnlyContactGetsOneMessageAboutAllJobs() throws Exception {
		job("1", "Lead", "Globex", 9);
		job("2", "Architect", "Globex", 8);
		person("kim", "Globex", null);

		assertThat(planner.propose(5, null, null, progress)).isEqualTo(1);
		assertThat(drafts()).extracting(Row::text).containsExactly("kim: Lead + Architect");

		// A third job turns up while the first message has no answer.
		job("3", "Principal", "Globex", 9);
		assertThat(planner.propose(5, null, null, progress)).isZero();
		assertThat(planner.companiesWithoutContact(5)).containsExactly("Globex");
	}

	@Test
	void saysWhyNothingWasWritten() {
		assertThat(planner.whyNone(null)).contains("no new job");

		job("1", "Lead", "Globex", 9);
		// Known by name only, as from the research.
		contacts.save(new Contact(null, "Kim", "Head", "Globex", null, null, ContactSource.RESEARCH, false, null));
		assertThat(planner.whyNone(null)).contains("1 good jobs", "nobody");

		person("lee", "Globex", null);
		assertThat(planner.whyNone(null)).isEmpty();
	}

	@Test
	void whoSaidNoIsNeverWrittenToAgain() throws Exception {
		contacts.doNotContact(person("kim", "Globex", null));
		job("1", "Lead", "Globex", 9);
		// Found once more, on another day.
		person("kim", "Globex", null);

		assertThat(planner.propose(5, null, null, progress)).isZero();
	}

	@Test
	void aJobIsWrittenAboutOnceEvenIfItIsOnTwoPortals() throws Exception {
		job("1", "Lead", "Globex", 9);
		person("kim", "Globex", null);
		planner.propose(5, null, null, progress);
		postings.saveScore(postings.save(new FoundJob("beta", "9", "https://beta.example.com/9", "Lead", "Globex", "Pune", null, "",
				PosterType.UNKNOWN, null), JobSource.PORTAL, null).id(), new JobScore(9, List.of(), ScoredBy.RULES));
		person("lee", "Globex", null);

		assertThat(planner.propose(5, null, null, progress)).isZero();
	}

	@Test
	void notMoreThanAskedForAndTheBestFirst() throws Exception {
		job("1", "Lead", "Globex", 8);
		job("2", "Architect", "Initech", 10);
		job("3", "Principal", "Umbrella", 7);
		person("kim", "Globex", null);
		person("lee", "Initech", null);
		person("pat", "Umbrella", null);

		assertThat(planner.propose(1, null, null, progress)).isEqualTo(1);
		assertThat(drafts()).extracting(Row::text).containsExactly("lee: Architect");
		assertThat(planner.propose(5, JobSource.LINKEDIN_POST, null, progress)).isZero();
		// Seven points are not enough.
		assertThat(planner.propose(5, null, null, progress)).isEqualTo(1);
	}

	@Test
	void parallelPlansWriteOnce() throws Exception {
		job("1", "Lead", "Globex", 9);
		person("kim", "Globex", null);
		int added = 0;
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			List<Future<Integer>> results = IntStream.range(0, 5)
				.mapToObj(i -> executor.submit(() -> planner.propose(5, null, null, progress)))
				.toList();
			for (Future<Integer> result : results) {
				added += result.get();
			}
		}

		assertThat(added).isEqualTo(1);
		assertThat(drafts()).hasSize(1);
	}

	@Test
	void whoPostedAJobIsAskedAboutIt() {
		Contact kim = contact(1, "Globex");
		Contact lee = contact(2, "Globex");
		OutreachJob lead = new OutreachJob(1, "Lead", "Globex", null, "", 9, null);
		OutreachJob architect = new OutreachJob(2, "Architect", "Globex", null, "", 8, 1L);

		assertThat(OutreachPlanner.plan(List.of(lead, architect), List.of(new Candidate(kim, 0, 0), new Candidate(lee, 0, 0))))
			.containsExactly(new Plan(lee, List.of(lead)), new Plan(kim, List.of(architect)));
		// A person who waits for an answer still counts as known: no message for two jobs to the other one.
		assertThat(OutreachPlanner.plan(List.of(lead, architect), List.of(new Candidate(kim, 1, 1), new Candidate(lee, 0, 0))))
			.containsExactly(new Plan(lee, List.of(lead)));
	}

	@Test
	void aGuessedAddressIsNoWayToReachSomebody() {
		assertThat(OutreachPlanner.channel(new Contact(1L, "Kim", null, "Globex", null, "kim@example.com", ContactSource.MANUAL, false, null)))
			.isNull();
		assertThat(OutreachPlanner.channel(new Contact(1L, "Kim", null, "Globex", null, "kim@example.com", ContactSource.MANUAL, true, null)))
			.isEqualTo(ActionType.EMAIL);
	}

	@Test
	void aPersonIsStoredOnce() {
		long id = contacts.save(new Contact(null, "Kim", "Recruiter", "Globex", "https://in.linkedin.com/in/Kim-1/?x=y", null,
				ContactSource.LINKEDIN_SEARCH, false, null));

		assertThat(contacts.save(new Contact(null, "Kim", "Lead recruiter", "Globex", "https://www.linkedin.com/in/kim-1", "kim@example.com",
				ContactSource.LINKEDIN_POST, true, true))).isEqualTo(id);
		assertThat(contacts.findAllowed()).singleElement().extracting(Candidate::contact)
			.isEqualTo(new Contact(id, "Kim", "Lead recruiter", "Globex", "https://www.linkedin.com/in/kim-1/", "kim@example.com",
					ContactSource.LINKEDIN_SEARCH, true, true));
	}

	private record Row(String type, String text) {
	}

	private List<Row> drafts() {
		return jdbcClient.sql("SELECT type, draft_text AS text FROM action WHERE status = 'PROPOSED'").query(Row.class).list();
	}

	private void job(String id, String title, String company, int score) {
		postings.saveScore(postings.save(new FoundJob("alpha", id, "https://alpha.example.com/" + id, title, company, "Pune", null, "",
				PosterType.UNKNOWN, null), JobSource.PORTAL, null).id(), new JobScore(score, List.of(), ScoredBy.RULES));
	}

	private long person(String name, String company, Boolean connected) {
		return contacts.save(new Contact(null, name, "Recruiter", company, "https://www.linkedin.com/in/" + name + "/", null,
				ContactSource.LINKEDIN_SEARCH, true, connected));
	}

	private static Contact contact(long id, String company) {
		return new Contact(id, "Kim", null, company, "https://www.linkedin.com/in/" + id + "/", null, ContactSource.MANUAL, true, null);
	}

	private static OutreachDrafter drafter(ActionType type) {
		return new OutreachDrafter() {

			@Override
			public ActionType type() {
				return type;
			}

			@Override
			public Draft draft(Contact contact, List<OutreachJob> jobs, RunEvents events) {
				return new Draft(null, contact.name() + ": " + String.join(" + ", jobs.stream().map(OutreachJob::title).toList()), null);
			}

		};
	}

}
