package com.jobhuntagent.app.tracker;

import java.util.Optional;

import com.jobhuntagent.domain.CompanySource;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class CompanyImportRepository {

	enum Outcome {

		INSERTED, UPDATED, UNCHANGED

	}

	record UpsertResult(long companyId, Outcome outcome) {
	}

	private final JdbcClient jdbcClient;

	CompanyImportRepository(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	/**
	 * Inserts the company, or updates the values the tracker states. Blank values keep what
	 * is stored, and the stored name, source and status always stay.
	 */
	UpsertResult upsert(TrackerCompany company) {
		// When nothing differs, the WHERE clause prevents the update and no row comes back.
		// xmax = 0 is how PostgreSQL shows that a returned row was inserted, not updated.
		Optional<UpsertResult> written = jdbcClient.sql("""
				INSERT INTO company AS c (name, segment, remote_model, bucket, hidden_gem, signal_score,
				                          hiring_probability, hiring_timeline, notes, source)
				VALUES (:name, :segment, :remoteModel, :bucket, COALESCE(CAST(:hiddenGem AS boolean), false),
				        :signalScore, :hiringProbability, :hiringTimeline, :notes, :source)
				ON CONFLICT (lower(name)) DO UPDATE SET
				    segment            = COALESCE(EXCLUDED.segment, c.segment),
				    remote_model       = COALESCE(EXCLUDED.remote_model, c.remote_model),
				    bucket             = COALESCE(EXCLUDED.bucket, c.bucket),
				    hidden_gem         = COALESCE(CAST(:hiddenGem AS boolean), c.hidden_gem),
				    signal_score       = COALESCE(EXCLUDED.signal_score, c.signal_score),
				    hiring_probability = COALESCE(EXCLUDED.hiring_probability, c.hiring_probability),
				    hiring_timeline    = COALESCE(EXCLUDED.hiring_timeline, c.hiring_timeline),
				    notes              = COALESCE(EXCLUDED.notes, c.notes)
				WHERE (c.segment, c.remote_model, c.bucket, c.hidden_gem, c.signal_score,
				       c.hiring_probability, c.hiring_timeline, c.notes)
				    IS DISTINCT FROM
				      (COALESCE(EXCLUDED.segment, c.segment),
				       COALESCE(EXCLUDED.remote_model, c.remote_model),
				       COALESCE(EXCLUDED.bucket, c.bucket),
				       COALESCE(CAST(:hiddenGem AS boolean), c.hidden_gem),
				       COALESCE(EXCLUDED.signal_score, c.signal_score),
				       COALESCE(EXCLUDED.hiring_probability, c.hiring_probability),
				       COALESCE(EXCLUDED.hiring_timeline, c.hiring_timeline),
				       COALESCE(EXCLUDED.notes, c.notes))
				RETURNING id, (xmax = 0) AS inserted
				""")
			.param("name", company.name())
			.param("segment", company.segment())
			.param("remoteModel", nameOf(company.remoteModel()))
			.param("bucket", nameOf(company.bucket()))
			.param("hiddenGem", company.hiddenGem())
			.param("signalScore", company.signalScore())
			.param("hiringProbability", company.hiringProbability())
			.param("hiringTimeline", company.hiringTimeline())
			.param("notes", company.notes())
			.param("source", CompanySource.TRACKER_IMPORT.name())
			.query((rs, rowNum) -> new UpsertResult(rs.getLong("id"),
					rs.getBoolean("inserted") ? Outcome.INSERTED : Outcome.UPDATED))
			.optional();
		return written.orElseGet(() -> new UpsertResult(findId(company.name()), Outcome.UNCHANGED));
	}

	/** Returns false when the company already has this signal. */
	boolean addSignal(long companyId, TrackerSignal signal) {
		return jdbcClient.sql("""
				INSERT INTO company_signal (company_id, smart_category, description, source_url)
				VALUES (:companyId, :category, :description, :sourceUrl)
				ON CONFLICT (company_id, smart_category, md5(description)) DO NOTHING
				""")
			.param("companyId", companyId)
			.param("category", signal.category().name())
			.param("description", signal.description())
			.param("sourceUrl", signal.sourceUrl())
			.update() == 1;
	}

	private long findId(String name) {
		return jdbcClient.sql("SELECT id FROM company WHERE lower(name) = lower(:name)")
			.param("name", name)
			.query(Long.class)
			.single();
	}

	private static String nameOf(Enum<?> value) {
		return value == null ? null : value.name();
	}

}
