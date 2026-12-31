package com.jobhuntagent.app.linkedin;

import java.util.ArrayList;
import java.util.List;

import com.jobhuntagent.app.outreach.Contact;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** What every {@link LinkedInContactFinder} has to do. */
abstract class LinkedInContactFinderContractTest {

	/** The people it has saved. */
	final List<Contact> saved = new ArrayList<>();

	abstract LinkedInContactFinder finder();

	@Test
	void findsPeopleWhoWorkThereNowTheRecruiterFirst() throws Exception {
		FakeLinkedIn linkedIn = new FakeLinkedIn().with("/people/",
				FakeLinkedIn.PERSON.formatted("Lee", "2nd", "Engineering Manager at Globex")
						+ FakeLinkedIn.PERSON.formatted("Kim", "1st", "Talent Acquisition at Globex")
						+ FakeLinkedIn.PERSON.formatted("Pat", "2nd", "Recruiter at Initech")
						+ FakeLinkedIn.PERSON.formatted("Sam", "2nd", "Recruiter, formerly Globex")
						+ FakeLinkedIn.PERSON.formatted("Ali", "2nd", "Accountant at Globex"));

		int found;
		try (LinkedInBrowser.Visit visit = linkedIn.browser.read(linkedIn.progress)) {
			found = finder().find(visit, "Globex", linkedIn.progress);
		}

		assertThat(found).isEqualTo(2);
		assertThat(saved).extracting(Contact::name).containsExactly("Kim", "Lee");
		assertThat(saved.getFirst().connected()).isTrue();
		assertThat(saved).extracting(Contact::email).containsOnlyNulls();
	}

}
