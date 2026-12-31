package com.jobhuntagent.app.linkedin;

import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import com.jobhuntagent.app.linkedin.LinkedInPages.Post;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The posts that were read. Those that are no hiring posts are kept too, so that nobody reads them again. */
@Repository
class LinkedInPosts {

	/** What the post offers; any part may be null. */
	record Offer(String company, String role, String stack, String location, String howToApply) {
	}

	record PostView(long id, String url, String author, String authorRole, String authorUrl, String company, String role,
			String stack, String location, String howToApply, String content, Long jobId, Integer score, Instant foundAt) {
	}

	private final JdbcClient jdbcClient;

	private final Clock clock;

	LinkedInPosts(JdbcClient jdbcClient, Clock clock) {
		this.jdbcClient = jdbcClient;
		this.clock = clock;
	}

	boolean isKnown(String url) {
		return jdbcClient.sql("SELECT EXISTS (SELECT 1 FROM linkedin_post WHERE post_url = :url)")
			.param("url", url)
			.query(Boolean.class)
			.single();
	}

	/** {@code offer}, {@code jobId} and {@code contactId} are null for a post that offers no job. */
	void save(Post post, Offer offer, Long jobId, Long contactId, long runId) {
		Offer known = (offer != null) ? offer : new Offer(null, null, null, null, null);
		jdbcClient.sql("""
				INSERT INTO linkedin_post (post_url, author, author_role, author_url, company, role, stack, location,
				    how_to_apply, content, job_id, contact_id, run_id, created_at)
				VALUES (:url, left(:author, 200), left(:authorRole, 300), :authorUrl, left(:company, 200), left(:role, 300), :stack,
				    left(:location, 300), :howToApply, :content, :job, :contact, :run, :now)
				ON CONFLICT (post_url) DO NOTHING
				""")
			.param("url", post.url())
			.param("author", post.author())
			.param("authorRole", post.authorRole(), Types.VARCHAR)
			.param("authorUrl", post.authorUrl(), Types.VARCHAR)
			.param("company", known.company(), Types.VARCHAR)
			.param("role", known.role(), Types.VARCHAR)
			.param("stack", known.stack(), Types.VARCHAR)
			.param("location", known.location(), Types.VARCHAR)
			.param("howToApply", known.howToApply(), Types.VARCHAR)
			.param("content", post.text().replace("\0", ""))
			.param("job", jobId, Types.BIGINT)
			.param("contact", contactId, Types.BIGINT)
			.param("run", runId)
			.param("now", clock.instant().atOffset(ZoneOffset.UTC))
			.update();
	}

	/** Hiring posts only, best first. */
	List<PostView> findHiringSince(Instant since) {
		return jdbcClient.sql("""
				SELECT l.id, l.post_url AS url, l.author, l.author_role, l.author_url, l.company, l.role, l.stack, l.location,
				    l.how_to_apply, l.content, l.job_id, p.score, l.created_at AS found_at
				FROM linkedin_post l JOIN job_posting p ON p.id = l.job_id
				WHERE l.created_at >= :since AND p.archived_at IS NULL
				ORDER BY p.score DESC NULLS LAST, l.id DESC LIMIT 300
				""").param("since", since.atOffset(ZoneOffset.UTC)).query(PostView.class).list();
	}

}
