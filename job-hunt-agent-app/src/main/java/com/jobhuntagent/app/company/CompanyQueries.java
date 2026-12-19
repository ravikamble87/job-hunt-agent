package com.jobhuntagent.app.company;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.jobhuntagent.app.company.CompanyDetails.SignalView;
import com.jobhuntagent.domain.CompanyBucket;
import com.jobhuntagent.domain.CompanySource;
import com.jobhuntagent.domain.CompanyStatus;
import com.jobhuntagent.domain.RemoteModel;
import com.jobhuntagent.domain.SmartCategory;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Read side of the target companies. */
@Repository
class CompanyQueries {

	/** A null filter matches everything. The casts tell PostgreSQL the type of a null. */
	private static final String FILTER = """
			WHERE (CAST(:bucket AS varchar) IS NULL OR bucket = :bucket)
			  AND (CAST(:status AS varchar) IS NULL OR status = :status)
			  AND (CAST(:segment AS varchar) IS NULL OR position(lower(:segment) IN lower(segment)) > 0)
			""";

	private final JdbcClient jdbcClient;

	CompanyQueries(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	/** Best signal score first. {@code segment} matches any part of the text, in any case. */
	CompanyPage find(CompanyBucket bucket, String segment, CompanyStatus status, int page, int size) {
		Map<String, Object> filter = new HashMap<>();
		filter.put("bucket", bucket == null ? null : bucket.name());
		filter.put("status", status == null ? null : status.name());
		filter.put("segment", segment == null || segment.isBlank() ? null : segment.strip());

		long total = jdbcClient.sql("SELECT count(*) FROM company " + FILTER).params(filter).query(Long.class).single();
		// The id makes the order unique, so no company is repeated or missed between pages.
		List<CompanyView> items = jdbcClient
			.sql("SELECT * FROM company " + FILTER
					+ "ORDER BY signal_score DESC NULLS LAST, lower(name), id LIMIT :size OFFSET :offset")
			.params(filter)
			.param("size", size)
			.param("offset", (long) page * size)
			.query((rs, rowNum) -> company(rs))
			.list();
		return new CompanyPage(items, page, size, total);
	}

	Optional<CompanyDetails> findById(long id) {
		return jdbcClient.sql("SELECT * FROM company WHERE id = :id")
			.param("id", id)
			.query((rs, rowNum) -> new CompanyDetails(company(rs), rs.getString("careers_url"),
					rs.getString("ats_type"), CompanySource.valueOf(rs.getString("source")), rs.getString("notes"),
					rs.getObject("created_at", OffsetDateTime.class).toInstant(), findSignals(id)))
			.optional();
	}

	/** Newest first; signals without a date come last, in S.M.A.R.T order. */
	private List<SignalView> findSignals(long companyId) {
		return jdbcClient.sql("""
				SELECT smart_category, description, source_url, observed_on
				FROM company_signal WHERE company_id = :companyId
				ORDER BY observed_on DESC NULLS LAST, position(smart_category IN 'SMART'), id
				""")
			.param("companyId", companyId)
			.query((rs, rowNum) -> new SignalView(SmartCategory.valueOf(rs.getString("smart_category")),
					rs.getString("description"), rs.getString("source_url"),
					rs.getObject("observed_on", LocalDate.class)))
			.list();
	}

	private static CompanyView company(ResultSet rs) throws SQLException {
		return new CompanyView(rs.getLong("id"), rs.getString("name"), rs.getString("segment"), rs.getString("city"),
				enumValue(RemoteModel.class, rs.getString("remote_model")),
				enumValue(CompanyBucket.class, rs.getString("bucket")), rs.getBoolean("hidden_gem"),
				rs.getBigDecimal("signal_score"), rs.getBigDecimal("opportunity_score"),
				rs.getBigDecimal("hiring_probability"), rs.getString("hiring_timeline"),
				CompanyStatus.valueOf(rs.getString("status")));
	}

	private static <E extends Enum<E>> E enumValue(Class<E> type, String name) {
		return name == null ? null : Enum.valueOf(type, name);
	}

}
