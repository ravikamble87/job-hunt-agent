package com.jobhuntagent.app.outreach;

import java.util.List;

import com.jobhuntagent.app.answers.CandidateFacts;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.OutreachSettings;
import com.jobhuntagent.domain.ContactSource;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;

/** What every {@link OutreachDrafter} has to do. */
abstract class OutreachDrafterContractTest {

	static final Contact KIM = new Contact(1L, "Kim Doe", "Recruiter", "Globex", "https://www.linkedin.com/in/kim/", null,
			ContactSource.LINKEDIN_POST, true, null);

	static final OutreachJob LEAD = new OutreachJob(1, "Java Lead | Kafka (12-18 yrs)", "Globex", "Pune", "Java, Kafka", 9, 1L);

	static final OutreachJob ARCHITECT = new OutreachJob(2, "Architect", "Globex", "Pune", "Java", 8, 1L);

	static final CandidateFacts FACTS = new CandidateFacts("Alex", "15+ years of Java and Kafka", List.of("Kubernetes certified"),
			"friendly");

	static final OutreachSettings SETTINGS = new OutreachSettings("Java engineer with 15+ years", 5, 21, null, null, List.of(), true);

	abstract OutreachDrafter drafter(FakeWork work);

	/** The most characters it may write. */
	abstract int limit();

	@Test
	void aGoodTextIsTakenAsItIs() throws Exception {
		FakeWork work = new FakeWork("\"Hi Kim, your Java Lead role fits my 15 years of Kafka. Is it still open?\"");

		Draft draft = draft(work, LEAD);

		assertThat(draft.text()).isEqualTo("Hi Kim, your Java Lead role fits my 15 years of Kafka. Is it still open?");
		assertThat(draft.warning()).isNull();
		assertThat(work.requests.getFirst().prompt()).contains("Kim Doe", "Globex", "15+ years of Java and Kafka");
		assertThat(work.requests.getFirst().tools()).isEmpty();
	}

	@Test
	void whatIsNotInTheFactsIsFlagged() throws Exception {
		assertThat(draft(new FakeWork("Hi Kim, 22 years for your Java Lead role."), LEAD).warning()).contains("22");
		assertThat(draft(new FakeWork("Java Lead? I am Kubernetes certified."), LEAD).warning()).contains("never be claimed");
		assertThat(draft(new FakeWork("Hi [Name], the Java Lead role?"), LEAD).warning()).contains("placeholder");
	}

	/** The signature is added by Gmail and LinkedIn. */
	@Test
	void theSignatureIsRemoved() throws Exception {
		assertThat(draft(new FakeWork("Hi Kim, is the Java Lead role open?\n\nBest regards,\nAlex"), LEAD).text())
			.isEqualTo("Hi Kim, is the Java Lead role open?");
	}

	@Test
	void oneMessageCanNameTwoRoles() throws Exception {
		FakeWork work = new FakeWork("I fit both the Java Lead and the Architect role. Which one would you put me forward for?");

		assertThat(draft(work, LEAD, ARCHITECT).warning()).isNull();
		assertThat(work.requests.getFirst().prompt()).contains("which one the person would put them forward for");
		assertThat(draft(new FakeWork("I fit the Java Lead role."), LEAD, ARCHITECT).warning()).contains("Architect");
	}

	@Test
	void withoutAModelThereIsAPlainText() throws Exception {
		for (OutreachJob[] jobs : List.of(new OutreachJob[] { LEAD }, new OutreachJob[] { LEAD, ARCHITECT })) {
			Draft draft = draft(new FakeWork((String) null), jobs);

			assertThat(draft.text()).contains("Kim", "Java Lead", "Globex").hasSizeLessThanOrEqualTo(limit());
			assertThat(draft.warning()).contains("standard text");
		}
		assertThat(draft(new FakeWork((String) null), LEAD, ARCHITECT).text()).contains("Architect", "Which one");
	}

	@Test
	void theLimitHoldsWhateverTheModelWrites() throws Exception {
		assertThat(draft(new FakeWork("Java Lead ".repeat(300)), LEAD).text()).hasSizeLessThanOrEqualTo(limit());
	}

	@Test
	void aPostWithoutACompanyIsNoProblem() throws Exception {
		OutreachJob job = new OutreachJob(3, "Java Lead", OutreachJob.POSTED_BY + "Kim Doe", null, "Java", 9, 1L);

		assertThat(draft(new FakeWork((String) null), job).text()).doesNotContain("Posted by");
	}

	Draft draft(FakeWork work, OutreachJob... jobs) throws InterruptedException {
		return drafter(work).draft(KIM, List.of(jobs), Mockito.mock(RunEvents.class));
	}

}
