package com.jobhuntagent.app.linkedin;

import java.util.List;

import com.jobhuntagent.app.linkedin.LinkedInPages.Job;
import com.jobhuntagent.app.linkedin.LinkedInPages.Person;
import com.jobhuntagent.app.settings.RelevanceSettings;
import com.jobhuntagent.domain.WorkMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class LinkedInPagesTest {

	private final Relevance relevance = new Relevance(new RelevanceSettings(List.of("Java", "Spring Boot"),
			List.of("Remote India", "Pune", "Bengaluru"), List.of(WorkMode.REMOTE)));

	@Test
	void readsAPost() {
		assertThat(LinkedInPages.posts(FakeLinkedIn.POST.formatted("7", "Recruiter at Globex", "1st", "We are <b>hiring</b>")
				+ "<div data-urn='urn:li:activity:8'>an advertisement</div>")).singleElement().satisfies(post -> {
					assertThat(post.url()).isEqualTo("https://www.linkedin.com/feed/update/urn:li:activity:7/");
					assertThat(post.author()).isEqualTo("Person 7");
					assertThat(post.authorRole()).isEqualTo("Recruiter at Globex");
					assertThat(post.authorUrl()).isEqualTo("https://www.linkedin.com/in/person-7");
					assertThat(post.connected()).isTrue();
					assertThat(post.text()).isEqualTo("We are hiring");
				});
	}

	@Test
	void readsJobsAndPeople() {
		assertThat(LinkedInPages.jobs(FakeLinkedIn.JOB.formatted("1234567", "Java Lead", "Globex", "Pune (Hybrid)")))
			.containsExactly(new Job("1234567", "https://www.linkedin.com/jobs/view/1234567/", "Java Lead", "Globex", "Pune (Hybrid)"));
		assertThat(LinkedInPages.people("<main>" + FakeLinkedIn.PERSON.formatted("Kim", "2nd", "Recruiter at Globex")
				+ FakeLinkedIn.PERSON.formatted("LinkedIn Member", "3rd+", "Recruiter") + "</main>"))
			.containsExactly(new Person("Kim", "Recruiter at Globex", "https://www.linkedin.com/in/Kim", false));
	}

	@Test
	void theSearchIsForTheNewestPosts() {
		assertThat(LinkedInPages.postSearch("(\"Java Lead\") AND hiring", 24))
			.isEqualTo("https://www.linkedin.com/search/results/content/?keywords=%28%22Java%20Lead%22%29%20AND%20hiring"
					+ "&datePosted=%22past-24h%22&sortBy=%22date_posted%22");
		assertThat(LinkedInPages.postSearch("x", 100)).contains("past-week");
	}

	@ParameterizedTest
	@CsvSource({ "Lead in Bangalore, true", "Lead (remote), true", "Lead in London, false", "London or Pune, true", "Lead, true" })
	void aPlaceIsRecognizedByItsOtherNames(String text, boolean fits) {
		assertThat(relevance.fitsPlace(text)).isEqualTo(fits);
	}

	@Test
	void theStackIsReadFromWholeWords() {
		assertThat(relevance.stackIn("spring boot and JavaScript")).containsExactly("Spring Boot");
		assertThat(relevance.fitsStack("JavaScript")).isFalse();
	}

	@ParameterizedTest
	@CsvSource({ "Send it to a.b@example.com., E-mail to a.b@example.com", "Apply: https://forms.example.com/x)., Form: https://forms.example.com/x",
			"DM me, Message to the author" })
	void howToApplyIsCopiedAndNotGuessed(String text, String expected) {
		assertThat(PostReader.howToApply(text)).isEqualTo(expected);
	}

}
