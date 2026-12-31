package com.jobhuntagent.app.linkedin;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.run.AgentStoppedException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** What every {@link LinkedInPostScout} has to do. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
abstract class LinkedInPostScoutContractTest {

	static final String OFFER = "We are hiring a Java Lead at Globex in Pune. Spring Boot, AWS. Write to jobs@example.com";

	@Autowired
	private JdbcClient jdbcClient;

	private long runId;

	/** {@code answers} are what the model says about the posts it is asked about; null means that it cannot be reached. */
	abstract LinkedInPostScout scout(FakeLinkedIn linkedIn, String... answers);

	@BeforeEach
	void startRun() {
		clean();
		runId = jdbcClient.sql("""
				INSERT INTO daily_run (run_date, trigger_type, status, started_at, deadline_at)
				VALUES ('2026-12-18', 'MANUAL', 'RUNNING', now(), now() + interval '1 hour') RETURNING id
				""").query(Long.class).single();
	}

	@AfterEach
	void clean() {
		jdbcClient.sql("TRUNCATE action, contact, linkedin_post, job_posting CASCADE").update();
		jdbcClient.sql("DELETE FROM daily_run").update();
	}

	@Test
	void savesTheJobAndItsAuthor() throws Exception {
		FakeLinkedIn linkedIn = new FakeLinkedIn().with("/content/", FakeLinkedIn.POST.formatted("7", "Recruiter", "1st", OFFER));

		assertThat(scout(linkedIn, answer("Globex", "Java Lead", "Pune")).scout(runId, linkedIn.progress)).isEqualTo(1);

		assertThat(jdbcClient.sql("""
				SELECT concat_ws('|', l.author, l.company, l.role, l.how_to_apply, c.email, c.connected, p.source, p.apply_here, p.score IS NOT NULL)
				FROM linkedin_post l JOIN contact c ON c.id = l.contact_id JOIN job_posting p ON p.id = l.job_id
				""").query(String.class).single())
			.isEqualTo("Person 7|Globex|Java Lead|E-mail to jobs@example.com|jobs@example.com|t|LINKEDIN_POST|f|t");
	}

	@Test
	void noOffersAndPostsThatDoNotFitAreLeftOut() throws Exception {
		FakeLinkedIn linkedIn = new FakeLinkedIn().with("/content/",
				FakeLinkedIn.POST.formatted("1", "Engineer", "2nd", "I am looking for a new role in Java. #opentowork")
						+ FakeLinkedIn.POST.formatted("2", "Recruiter", "2nd", "We are hiring a PHP developer in Pune")
						+ FakeLinkedIn.POST.formatted("3", "Recruiter", "2nd", "We are hiring a Java developer in London"));

		assertThat(scout(linkedIn, "must not be asked").scout(runId, linkedIn.progress)).isZero();

		assertThat(jdbcClient.sql("SELECT count(*) FROM linkedin_post WHERE job_id IS NULL").query(Integer.class).single()).isEqualTo(3);
		assertThat(jdbcClient.sql("SELECT count(*) FROM contact").query(Integer.class).single()).isZero();
	}

	/** The model says something that the post does not. */
	@Test
	void whatTheModelInventsDoesNotCount() throws Exception {
		FakeLinkedIn linkedIn = new FakeLinkedIn().with("/content/", FakeLinkedIn.POST.formatted("7", "Recruiter", "2nd", OFFER));

		assertThat(scout(linkedIn, answer("Initech", "Java Lead", "Pune")).scout(runId, linkedIn.progress)).isZero();
	}

	@Test
	void notMorePostsThanAllowedAndNoneTwice() throws Exception {
		String one = FakeLinkedIn.POST.formatted("1", "Recruiter", "2nd", OFFER);
		String two = one + FakeLinkedIn.POST.formatted("2", "Recruiter", "2nd", OFFER);
		String five = two + FakeLinkedIn.POST.formatted("3", "Recruiter", "2nd", OFFER)
				+ FakeLinkedIn.POST.formatted("4", "Recruiter", "2nd", OFFER);
		FakeLinkedIn linkedIn = new FakeLinkedIn().with("/content/", one, two, five);
		LinkedInPostScout scout = scout(linkedIn, answer("Globex", "Java Lead", "Pune"));

		// The settings allow three.
		assertThat(scout.scout(runId, linkedIn.progress)).isEqualTo(3);
		assertThat(scout.scout(runId, linkedIn.progress)).isZero();
	}

	@Test
	void aPostThatNobodyCouldReadIsReadTheNextTime() throws Exception {
		FakeLinkedIn linkedIn = new FakeLinkedIn().with("/content/", FakeLinkedIn.POST.formatted("7", "Recruiter", "2nd", OFFER));

		assertThatExceptionOfType(AgentStoppedException.class)
			.isThrownBy(() -> scout(linkedIn, (String) null).scout(runId, linkedIn.progress));
		assertThat(scout(linkedIn, answer("Globex", "Java Lead", "Pune")).scout(runId, linkedIn.progress)).isEqualTo(1);
	}

	@Test
	void anUnknownPageIsAReasonToStop() {
		FakeLinkedIn linkedIn = new FakeLinkedIn().with("/content/", "<p>All new!</p>");

		assertThatExceptionOfType(AgentStoppedException.class).isThrownBy(() -> scout(linkedIn, "").scout(runId, linkedIn.progress));
	}

	static String answer(String company, String role, String location) {
		return """
				{"offersJob": true, "author": "RECRUITER", "company": "%s", "role": "%s", "stack": "Java", "location": "%s"}"""
			.formatted(company, role, location);
	}

}
