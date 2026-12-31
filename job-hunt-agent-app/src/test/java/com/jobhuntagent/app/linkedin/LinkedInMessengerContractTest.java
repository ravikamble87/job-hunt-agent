package com.jobhuntagent.app.linkedin;

import com.jobhuntagent.app.outreach.Contact;
import com.jobhuntagent.app.outreach.Delivery;
import com.jobhuntagent.app.outreach.LinkedInMessenger;
import com.jobhuntagent.app.run.AgentRunner;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.domain.ContactSource;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** What every {@link LinkedInMessenger} has to do. */
abstract class LinkedInMessengerContractTest {

	static final Contact KIM = new Contact(1L, "Kim Doe", null, "Globex", "https://www.linkedin.com/in/kim/", null,
			ContactSource.LINKEDIN_SEARCH, true, null);

	enum Situation {

		WORKS, OTHER_NAME, ALREADY_INVITED, NO_FORM, WARNING_BEFORE, WARNING_AFTER, NO_CONFIRMATION, CLOSED_WHILE_SENDING

	}

	private final AgentRunner.Progress progress = Mockito.mock(AgentRunner.Progress.class);

	abstract LinkedInMessenger messenger(Situation situation);

	/** The text that was sent, or null. */
	abstract String sent();

	@Test
	void sendsAnInvitationAndAMessage() throws Exception {
		assertThat(messenger(Situation.WORKS).invite(KIM, "Hi Kim", progress)).isEqualTo(new Delivery.Sent(null));
		assertThat(sent()).isEqualTo("Hi Kim");
		assertThat(messenger(Situation.WORKS).message(KIM, "Hello Kim", progress)).isEqualTo(new Delivery.Sent(null));
		assertThat(sent()).isEqualTo("Hello Kim");
	}

	@Test
	void theWrongPersonGetsNothing() throws Exception {
		assertThat(messenger(Situation.OTHER_NAME).invite(KIM, "Hi", progress)).isInstanceOf(Delivery.NotSent.class);
		assertThat(messenger(Situation.OTHER_NAME).message(KIM, "Hi", progress)).isInstanceOf(Delivery.NotSent.class);
		assertThat(sent()).isNull();
	}

	@Test
	void nobodyIsInvitedTwice() throws Exception {
		assertThat(messenger(Situation.ALREADY_INVITED).invite(KIM, "Hi", progress)).isInstanceOf(Delivery.NotSent.class);
		assertThat(messenger(Situation.NO_FORM).invite(KIM, "Hi", progress)).isInstanceOf(Delivery.NotSent.class);
		assertThat(messenger(Situation.NO_FORM).message(KIM, "Hi", progress)).isInstanceOf(Delivery.NotSent.class);
		assertThat(sent()).isNull();
	}

	@Test
	void beforeTheLastClickAWarningMeansThatNothingWasSent() {
		assertThatExceptionOfType(AgentStoppedException.class)
			.isThrownBy(() -> messenger(Situation.WARNING_BEFORE).invite(KIM, "Hi", progress));
		assertThat(sent()).isNull();
	}

	@Test
	void afterTheLastClickNothingIsCertain() throws Exception {
		for (Situation situation : new Situation[] { Situation.WARNING_AFTER, Situation.NO_CONFIRMATION, Situation.CLOSED_WHILE_SENDING }) {
			assertThat(messenger(situation).invite(KIM, "Hi", progress)).isInstanceOf(Delivery.Unclear.class);
			assertThat(Thread.interrupted()).isEqualTo(situation == Situation.CLOSED_WHILE_SENDING);
		}
	}

}
