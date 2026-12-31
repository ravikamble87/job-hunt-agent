package com.jobhuntagent.app.linkedin;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;

import com.jobhuntagent.app.linkedin.LinkedInPages.Post;
import com.jobhuntagent.app.linkedin.LinkedInPosts.Offer;
import com.jobhuntagent.app.llm.LlmException;
import com.jobhuntagent.app.outreach.Contact;
import com.jobhuntagent.app.outreach.Contacts;
import com.jobhuntagent.app.outreach.OutreachJob;
import com.jobhuntagent.app.run.AgentRunner.Progress;
import com.jobhuntagent.app.run.AgentStoppedException;
import com.jobhuntagent.app.settings.LinkedInSettings;
import com.jobhuntagent.app.sweep.FoundJob;
import com.jobhuntagent.app.sweep.JobDetails;
import com.jobhuntagent.app.sweep.JobMatchScorer;
import com.jobhuntagent.app.sweep.JobPostings;
import com.jobhuntagent.domain.ContactSource;
import com.jobhuntagent.domain.JobSource;
import com.jobhuntagent.domain.PosterType;
import org.jsoup.Jsoup;

import org.springframework.stereotype.Component;

/** Reads the search for posts from top to bottom, the newest first. */
@Component
class BrowserPostScout implements LinkedInPostScout {

	/** Without new posts after this many moves down, the list has ended. */
	private static final int MOST_EMPTY_SCROLLS = 3;

	private final LinkedInBrowser browser;

	private final LinkedInSettings settings;

	private final PostReader reader;

	private final LinkedInPosts posts;

	private final Contacts contacts;

	private final JobPostings jobs;

	private final JobMatchScorer scorer;

	BrowserPostScout(LinkedInBrowser browser, LinkedInSettings settings, PostReader reader, LinkedInPosts posts,
			Contacts contacts, JobPostings jobs, JobMatchScorer scorer) {
		this.browser = browser;
		this.settings = settings;
		this.reader = reader;
		this.posts = posts;
		this.contacts = contacts;
		this.jobs = jobs;
		this.scorer = scorer;
	}

	@Override
	public int scout(long runId, Progress progress) throws AgentStoppedException, InterruptedException {
		List<Post> found = scan(progress);
		progress.events().say("I saw " + found.size() + " posts. Now I read them.");
		int hiring = 0;
		String problem = null;
		// The page is closed by now: reading takes a while, and LinkedIn need not wait for it.
		for (Post post : found) {
			if (posts.isKnown(post.url())) {
				continue;
			}
			progress.doing("Reading the post of " + post.author() + ".");
			try {
				Optional<Offer> offer = reader.read(post, progress.events());
				if (offer.isPresent()) {
					save(post, offer.get(), runId, progress);
					hiring++;
				}
				else {
					posts.save(post, null, null, null, runId);
				}
				progress.found(1, offer.isPresent() ? 1 : 0);
			}
			catch (LlmException ex) {
				problem = ex.getMessage();
			}
		}
		if (problem != null) {
			throw new AgentStoppedException("I found " + hiring + " hiring posts, but could not read all posts. " + problem);
		}
		return hiring;
	}

	private List<Post> scan(Progress progress) throws AgentStoppedException, InterruptedException {
		Map<String, Post> found = new LinkedHashMap<>();
		try (LinkedInBrowser.Visit visit = browser.read(progress)) {
			String html = visit.open(LinkedInPages.postSearch(settings.postQuery(), settings.postsPastHours()), LinkedInPages.POST,
					"Looking for hiring posts.").html();
			LinkedInPages.posts(html).forEach(post -> found.putIfAbsent(post.id(), post));
			if (found.isEmpty() && Jsoup.parse(html).selectFirst(LinkedInPages.POST) != null) {
				throw new AgentStoppedException("The posts look different than expected.");
			}
			for (int empty = 0; found.size() < settings.postsToScan() && empty < MOST_EMPTY_SCROLLS;) {
				int before = found.size();
				progress.doing("Moving down to see more posts. " + before + " so far.");
				LinkedInPages.posts(visit.scroll().html()).forEach(post -> found.putIfAbsent(post.id(), post));
				empty = (found.size() == before) ? empty + 1 : 0;
			}
		}
		return found.values().stream().limit(settings.postsToScan()).toList();
	}

	private void save(Post post, Offer offer, long runId, Progress progress) throws InterruptedException {
		String company = (offer.company() != null) ? offer.company() : OutreachJob.POSTED_BY + post.author();
		Matcher email = PostReader.EMAIL.matcher(post.text());
		Long contact = contacts.save(new Contact(null, post.author(), post.authorRole(), company, post.authorUrl(),
				email.find() ? email.group() : null, ContactSource.LINKEDIN_POST, true, post.connected()));
		FoundJob job = new FoundJob(LinkedInBrowser.PLACE, "post-" + post.id(), post.url(), offer.role(), company, offer.location(),
				null, post.text(), PosterType.RECRUITER, null);
		long id = jobs.save(job, JobSource.LINKEDIN_POST, runId).id();
		// One answers a post, and does not apply through a button.
		jobs.saveDetails(id, new JobDetails(post.text(), false, null));
		jobs.saveScore(id, scorer.score(job, progress.events()));
		posts.save(post, offer, id, contact, runId);
		progress.events().say(post.author() + " is looking for: " + offer.role() + ".");
	}

}
