package com.jobhuntagent.app.linkedin;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import com.jobhuntagent.app.linkedin.LinkedInPages.Person;
import com.jobhuntagent.app.outreach.Contact;
import com.jobhuntagent.app.outreach.Contacts;
import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.sweep.JobFingerprint;
import com.jobhuntagent.domain.ContactSource;

import org.springframework.stereotype.Component;

/** Uses the search for people. Only somebody whose headline names the company is taken. */
@Component
class BrowserContactFinder implements LinkedInContactFinder {

	private static final int MOST = 3;

	private static final Pattern RECRUITER = Pattern.compile("recruit|talent|\\bta\\b|\\bhr\\b|human resources|hiring|people partner",
			Pattern.CASE_INSENSITIVE);

	private static final Pattern MANAGER = Pattern.compile("engineering manager|head of|director|vp\\b|development manager|delivery manager",
			Pattern.CASE_INSENSITIVE);

	private static final Pattern LEAD = Pattern.compile("architect|principal|lead|staff", Pattern.CASE_INSENSITIVE);

	private final Contacts contacts;

	BrowserContactFinder(Contacts contacts) {
		this.contacts = contacts;
	}

	@Override
	public int find(LinkedInBrowser.Visit visit, String company, Progress progress)
			throws AgentStoppedException, InterruptedException {
		String html = visit.open(LinkedInPages.peopleSearch(company + " recruiter OR \"talent acquisition\" OR \"engineering manager\""),
				LinkedInPages.PERSON, "Looking for somebody to talk to at " + company + ".").html();
		String name = JobFingerprint.company(company);
		List<Person> people = LinkedInPages.people(html)
			.stream()
			.filter(person -> person.role() != null && rank(person) < 3)
			// "Formerly at" is no help. The name of the company may be a part of a longer one, but only as whole words.
			.filter(person -> !person.role().toLowerCase(Locale.ROOT).matches(".*\\b(ex|former|formerly)[- ].*"))
			.filter(person -> (" " + JobFingerprint.company(person.role() + " x") + " ").contains(" " + name + " "))
			.sorted(Comparator.comparingInt(BrowserContactFinder::rank).thenComparing(person -> !person.connected()))
			.limit(MOST)
			.toList();
		for (Person person : people) {
			contacts.save(new Contact(null, person.name(), person.role(), company, person.url(), null, ContactSource.LINKEDIN_SEARCH,
					true, person.connected()));
		}
		progress.found(people.size(), people.size());
		progress.events().say(people.isEmpty() ? "I found nobody at " + company + "." : "I found " + people.size() + " people at " + company + ".");
		return people.size();
	}

	private static int rank(Person person) {
		return RECRUITER.matcher(person.role()).find() ? 0 : MANAGER.matcher(person.role()).find() ? 1
				: LEAD.matcher(person.role()).find() ? 2 : 3;
	}

}
