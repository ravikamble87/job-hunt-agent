package com.jobhuntagent.app.company;

import java.math.BigDecimal;
import java.sql.Types;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import com.jobhuntagent.domain.CompanyBucket;
import com.jobhuntagent.domain.SmartCategory;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionOperations;

/** Writes what the research found, and remembers which companies LinkedIn was asked about. */
@Repository
public class TargetCompanies {

	record Signal(SmartCategory category, String description, String sourceUrl) {
	}

	/** Any text may be null; the scores go from 1 to 10. */
	record Finding(String name, String segment, String city, CompanyBucket bucket, BigDecimal signalScore,
			BigDecimal opportunityScore, BigDecimal hiringProbability, String hiringTimeline, String careersUrl, String whyNow,
			String fitNotes, String likelyHiringNeed, List<Signal> signals) {
	}

	private final JdbcClient jdbcClient;

	private final TransactionOperations transaction;

	private final Clock clock;

	TargetCompanies(JdbcClient jdbcClient, TransactionOperations transaction, Clock clock) {
		this.jdbcClient = jdbcClient;
		this.transaction = transaction;
		this.clock = clock;
	}

	/** Known companies get the new facts; what the user wrote about them stays. */
	void save(Finding finding) {
		transaction.executeWithoutResult(status -> {
			long id = jdbcClient.sql("""
					INSERT INTO company AS c (name, segment, city, bucket, signal_score, opportunity_score, hiring_probability,
					    hiring_timeline, careers_url, source, created_at)
					VALUES (left(:name, 200), left(:segment, 200), left(:city, 100), :bucket, :signal, :opportunity, :probability,
					    left(:timeline, 100), :careers, 'ACCELERATOR_0', :now)
					ON CONFLICT (lower(name)) DO UPDATE
					SET segment = COALESCE(c.segment, EXCLUDED.segment), city = COALESCE(c.city, EXCLUDED.city),
					    bucket = COALESCE(EXCLUDED.bucket, c.bucket), signal_score = COALESCE(EXCLUDED.signal_score, c.signal_score),
					    opportunity_score = COALESCE(EXCLUDED.opportunity_score, c.opportunity_score),
					    hiring_probability = COALESCE(EXCLUDED.hiring_probability, c.hiring_probability),
					    hiring_timeline = COALESCE(EXCLUDED.hiring_timeline, c.hiring_timeline),
					    careers_url = COALESCE(c.careers_url, EXCLUDED.careers_url)
					RETURNING id
					""")
				.param("name", finding.name())
				.param("segment", finding.segment(), Types.VARCHAR)
				.param("city", finding.city(), Types.VARCHAR)
				.param("bucket", (finding.bucket() != null) ? finding.bucket().name() : null, Types.VARCHAR)
				.param("signal", finding.signalScore(), Types.NUMERIC)
				.param("opportunity", finding.opportunityScore(), Types.NUMERIC)
				.param("probability", finding.hiringProbability(), Types.NUMERIC)
				.param("timeline", finding.hiringTimeline(), Types.VARCHAR)
				.param("careers", finding.careersUrl(), Types.VARCHAR)
				.param("now", now())
				.query(Long.class)
				.single();
			for (Signal signal : finding.signals()) {
				jdbcClient.sql("""
						INSERT INTO company_signal (company_id, observed_on, smart_category, description, source_url)
						VALUES (:company, CAST(:now AS date), :category, :description, :source) ON CONFLICT DO NOTHING
						""")
					.param("company", id)
					.param("now", now())
					.param("category", signal.category().name())
					.param("description", signal.description())
					.param("source", signal.sourceUrl(), Types.VARCHAR)
					.update();
			}
			jdbcClient.sql("""
					INSERT INTO company_research AS r (company_id, why_now, fit_notes, likely_hiring_need, updated_at)
					VALUES (:company, :whyNow, :fit, :need, :now)
					ON CONFLICT (company_id) DO UPDATE
					SET why_now = COALESCE(EXCLUDED.why_now, r.why_now), fit_notes = COALESCE(EXCLUDED.fit_notes, r.fit_notes),
					    likely_hiring_need = COALESCE(EXCLUDED.likely_hiring_need, r.likely_hiring_need), updated_at = EXCLUDED.updated_at
					""")
				.param("company", id)
				.param("whyNow", finding.whyNow(), Types.VARCHAR)
				.param("fit", finding.fitNotes(), Types.VARCHAR)
				.param("need", finding.likelyHiringNeed(), Types.VARCHAR)
				.param("now", now())
				.update();
		});
	}

	/** Those that were never looked up on LinkedIn, or longest ago; the most promising first. At most once a week each. */
	public List<String> dueOnLinkedIn(int most) {
		return jdbcClient.sql("""
				SELECT name FROM company
				WHERE status = 'TARGET' AND (linkedin_checked_at IS NULL OR linkedin_checked_at < CAST(:now AS timestamptz) - interval '7 days')
				ORDER BY linkedin_checked_at NULLS FIRST, signal_score DESC NULLS LAST, id LIMIT :most
				""").param("now", now()).param("most", most).query(String.class).list();
	}

	public void checkedOnLinkedIn(String name) {
		jdbcClient.sql("UPDATE company SET linkedin_checked_at = :now WHERE lower(name) = lower(:name)")
			.param("now", now())
			.param("name", name)
			.update();
	}

	/** For the research, which should find others. */
	List<String> names() {
		return jdbcClient.sql("SELECT name FROM company ORDER BY id DESC LIMIT 150").query(String.class).list();
	}

	private OffsetDateTime now() {
		return clock.instant().atOffset(ZoneOffset.UTC);
	}

}
