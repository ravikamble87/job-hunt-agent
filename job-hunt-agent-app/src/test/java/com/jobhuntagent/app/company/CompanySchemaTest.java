package com.jobhuntagent.app.company;

import java.util.Arrays;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.domain.CompanyBucket;
import com.jobhuntagent.domain.CompanySource;
import com.jobhuntagent.domain.CompanyStatus;
import com.jobhuntagent.domain.RemoteModel;
import com.jobhuntagent.domain.SmartCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.junit.jupiter.params.provider.Arguments.arguments;

// @Transactional rolls each test back, so no rows are left for other tests.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class CompanySchemaTest {

	private static final Pattern QUOTED_VALUE = Pattern.compile("'([^']+)'");

	private final JdbcClient jdbcClient;

	@Autowired
	CompanySchemaTest(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	static Stream<Arguments> enumColumns() {
		return Stream.of(arguments("ck_company_remote_model", RemoteModel.class),
				arguments("ck_company_bucket", CompanyBucket.class),
				arguments("ck_company_status", CompanyStatus.class),
				arguments("ck_company_source", CompanySource.class),
				arguments("ck_company_signal_smart_category", SmartCategory.class));
	}

	/** Compares both ways, so a value added on only one side fails the test. */
	@ParameterizedTest
	@MethodSource("enumColumns")
	void checkConstraintMatchesTheJavaEnum(String constraint, Class<? extends Enum<?>> enumType) {
		String definition = jdbcClient.sql("SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = :name"
					+ " AND connamespace = current_schema()::regnamespace")
			.param("name", constraint)
			.query(String.class)
			.single();
		Set<String> allowed = QUOTED_VALUE.matcher(definition)
			.results()
			.map((MatchResult match) -> match.group(1))
			.collect(Collectors.toSet());

		assertThat(allowed)
			.containsExactlyInAnyOrderElementsOf(Arrays.stream(enumType.getEnumConstants()).map(Enum::name).toList());
	}

	@Test
	void newCompanyDefaultsToTargetAndNotHiddenGem() {
		long id = insertCompany("Acme");

		assertThat(jdbcClient.sql("SELECT status FROM company WHERE id = :id").param("id", id).query(String.class).single())
			.isEqualTo(CompanyStatus.TARGET.name());
		assertThat(
				jdbcClient.sql("SELECT hidden_gem FROM company WHERE id = :id").param("id", id).query(Boolean.class).single())
			.isFalse();
	}

	@Test
	void companyNameIsUniqueIgnoringCase() {
		insertCompany("Acme");

		assertThatExceptionOfType(DuplicateKeyException.class).isThrownBy(() -> insertCompany("ACME"));
	}

	@Test
	void blankCompanyNameIsRejected() {
		assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(() -> insertCompany("  "))
			.withMessageContaining("ck_company_name_not_blank");
	}

	@ParameterizedTest
	@CsvSource({ "signal_score,0", "signal_score,11", "opportunity_score,0", "opportunity_score,11",
			"hiring_probability,0", "hiring_probability,11" })
	void scoreOutsideOneToTenIsRejected(String column, int score) {
		long id = insertCompany("Acme");

		assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(() -> setScore(id, column, score))
			.withMessageContaining("ck_company_" + column);
	}

	@ParameterizedTest
	@ValueSource(strings = { "signal_score", "opportunity_score", "hiring_probability" })
	void scoresOneAndTenAreAccepted(String column) {
		long id = insertCompany("Acme");

		assertThat(setScore(id, column, 1)).isEqualTo(1);
		assertThat(setScore(id, column, 10)).isEqualTo(1);
	}

	@Test
	void sameSignalTwiceIsRejected() {
		long id = insertCompany("Acme");
		insertSignal(id, SmartCategory.S, "Raised Series C");

		assertThatExceptionOfType(DuplicateKeyException.class)
			.isThrownBy(() -> insertSignal(id, SmartCategory.S, "Raised Series C"));
	}

	@Test
	void deletingACompanyDeletesItsSignals() {
		long id = insertCompany("Acme");
		insertSignal(id, SmartCategory.S, "Raised Series C");
		insertSignal(id, SmartCategory.M, "Opened a Pune office");

		jdbcClient.sql("DELETE FROM company WHERE id = :id").param("id", id).update();

		assertThat(jdbcClient.sql("SELECT count(*) FROM company_signal WHERE company_id = :id")
			.param("id", id)
			.query(Long.class)
			.single()).isZero();
	}

	private long insertCompany(String name) {
		return jdbcClient.sql("INSERT INTO company (name, source) VALUES (:name, :source) RETURNING id")
			.param("name", name)
			.param("source", CompanySource.MANUAL.name())
			.query(Long.class)
			.single();
	}

	// The column name comes only from the test parameters above, never from outside.
	private int setScore(long id, String column, int score) {
		return jdbcClient.sql("UPDATE company SET " + column + " = :score WHERE id = :id")
			.param("score", score)
			.param("id", id)
			.update();
	}

	private void insertSignal(long companyId, SmartCategory category, String description) {
		jdbcClient.sql("""
				INSERT INTO company_signal (company_id, smart_category, description)
				VALUES (:companyId, :category, :description)
				""")
			.param("companyId", companyId)
			.param("category", category.name())
			.param("description", description)
			.update();
	}

}
