package com.jobhuntagent.app.company;

import java.util.List;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.domain.CompanyBucket;
import com.jobhuntagent.domain.CompanyStatus;
import com.jobhuntagent.domain.SmartCategory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

// @Transactional rolls each test back, so no rows are left for other tests.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class CompanyQueriesTest {

	private final JdbcClient jdbcClient;

	private final CompanyQueries queries;

	@Autowired
	CompanyQueriesTest(JdbcClient jdbcClient, CompanyQueries queries) {
		this.jdbcClient = jdbcClient;
		this.queries = queries;
	}

	@BeforeEach
	void insertCompanies() {
		jdbcClient.sql("""
				INSERT INTO company (name, segment, bucket, signal_score, status, source) VALUES
				    ('Globex',   'Banking',          'TARGET_IMMEDIATELY', 7,    'TARGET', 'MANUAL'),
				    ('acme',     'FinTech 100% SaaS', 'TARGET_IMMEDIATELY', 9,    'TARGET', 'MANUAL'),
				    ('Initech',  'Fintech',          'EARLY_SIGNAL',       7,    'PAUSED', 'MANUAL'),
				    ('Umbrella', NULL,               NULL,                 NULL, 'TARGET', 'MANUAL')
				""").update();
	}

	@Test
	void sortsByScoreThenNameWithUnscoredLast() {
		assertThat(names(null, null, null)).containsExactly("acme", "Globex", "Initech", "Umbrella");
	}

	@Test
	void filtersCanBeCombined() {
		assertThat(names(CompanyBucket.TARGET_IMMEDIATELY, null, null)).containsExactly("acme", "Globex");
		assertThat(names(null, "fintech", null)).containsExactly("acme", "Initech");
		assertThat(names(null, " ", CompanyStatus.PAUSED)).containsExactly("Initech");
		assertThat(names(CompanyBucket.TARGET_IMMEDIATELY, "FINTECH", CompanyStatus.TARGET)).containsExactly("acme");
	}

	@Test
	void segmentIsPlainTextNotAPattern() {
		assertThat(names(null, "100%", null)).containsExactly("acme");
		assertThat(names(null, "F%h", null)).isEmpty();
	}

	@Test
	void pagesSplitTheListAndKeepTheTotal() {
		CompanyPage second = queries.find(null, null, null, 1, 3);

		assertThat(second.items()).extracting(CompanyView::name).containsExactly("Umbrella");
		assertThat(second.totalItems()).isEqualTo(4);
		assertThat(queries.find(null, null, null, Integer.MAX_VALUE, 100).items()).isEmpty();
	}

	@Test
	void detailsIncludeSignalsNewestFirstThenInSmartOrder() {
		long id = queries.find(null, null, null, 0, 1).items().getFirst().id();
		jdbcClient.sql("""
				INSERT INTO company_signal (company_id, smart_category, description, observed_on) VALUES
				    (:id, 'T', 'New CTO', NULL), (:id, 'S', 'Raised Series C', NULL), (:id, 'R', 'Big deal', '2026-12-01')
				""").param("id", id).update();

		assertThat(queries.findById(id)).hasValueSatisfying(details -> {
			assertThat(details.company().name()).isEqualTo("acme");
			assertThat(details.signals()).extracting(CompanyDetails.SignalView::category)
				.containsExactly(SmartCategory.R, SmartCategory.S, SmartCategory.T);
		});
		assertThat(queries.findById(-1)).isEmpty();
	}

	private List<String> names(CompanyBucket bucket, String segment, CompanyStatus status) {
		return queries.find(bucket, segment, status, 0, 100).items().stream().map(CompanyView::name).toList();
	}

}
