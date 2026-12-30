package com.jobhuntagent.app.tracker;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.settings.PathSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

// Not @Transactional: the import must commit or roll back by itself, as in production.
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class TrackerImportServiceTest {

	private final JdbcClient jdbcClient;

	private final CompanyImportRepository repository;

	private final TransactionOperations transaction;

	@TempDir
	private Path folder;

	@Autowired
	TrackerImportServiceTest(JdbcClient jdbcClient, CompanyImportRepository repository,
			TransactionOperations transaction) {
		this.jdbcClient = jdbcClient;
		this.repository = repository;
		this.transaction = transaction;
	}

	@BeforeEach
	@AfterEach
	void deleteCompanies() {
		jdbcClient.sql("DELETE FROM company").update();
	}

	@Test
	void importStoresCompaniesAndSignals() {
		ImportReport report = run(twoCompanies(), false);

		assertThat(report).extracting(ImportReport::dryRun, ImportReport::rowsRead, ImportReport::companiesInserted,
				ImportReport::companiesUpdated, ImportReport::companiesUnchanged, ImportReport::signalsAdded)
			.containsExactly(false, 3, 2, 0, 0, 1);
		assertThat(company("Acme")).containsEntry("segment", "FinTech")
			.containsEntry("bucket", "TARGET_IMMEDIATELY")
			.containsEntry("remote_model", "REMOTE_FIRST")
			.containsEntry("hiring_timeline", "Immediate")
			.containsEntry("source", "TRACKER_IMPORT")
			.containsEntry("status", "TARGET");
	}

	@Test
	void secondImportChangesNothing() {
		run(twoCompanies(), false);
		List<Map<String, Object>> before = allRows();

		ImportReport report = run(twoCompanies(), false);

		assertThat(report).extracting(ImportReport::companiesInserted, ImportReport::companiesUpdated,
				ImportReport::companiesUnchanged, ImportReport::signalsAdded)
			.containsExactly(0, 0, 2, 0);
		assertThat(allRows()).isEqualTo(before);
	}

	@Test
	void dryRunReportsTheSameCountsButStoresNothing() {
		ImportReport dryRun = run(twoCompanies(), true);

		assertThat(dryRun.dryRun()).isTrue();
		assertThat(allRows()).isEmpty();
		assertThat(run(twoCompanies(), false)).usingRecursiveComparison().ignoringFields("dryRun").isEqualTo(dryRun);
	}

	@Test
	void changedValuesAreUpdatedAndNewSignalsAdded() {
		run(new TrackerFixture().heat("Acme", 5, "Early Signal", "Raised Series B"), false);

		ImportReport report = run(new TrackerFixture().heat("ACME", 8, "Target Immediately", "Raised Series C"), false);

		assertThat(report).extracting(ImportReport::companiesInserted, ImportReport::companiesUpdated,
				ImportReport::signalsAdded)
			.containsExactly(0, 1, 1);
		// The first spelling of the name stays.
		assertThat(company("Acme")).containsEntry("bucket", "TARGET_IMMEDIATELY");
		assertThat(signalCount()).isEqualTo(2);
	}

	@Test
	void blankCellsKeepStoredValues() {
		run(new TrackerFixture().heat("Acme", 5, "Early Signal", "Raised Series B"), false);

		ImportReport report = run(new TrackerFixture().heatRow(1, "Acme"), false);

		assertThat(report.companiesUnchanged()).isEqualTo(1);
		assertThat(company("Acme")).containsEntry("bucket", "EARLY_SIGNAL").containsEntry("notes", "Some notes");
	}

	@Test
	void statusAndSourceSetElsewhereAreKept() {
		jdbcClient.sql("INSERT INTO company (name, source, status) VALUES ('Acme', 'MANUAL', 'PAUSED')").update();

		ImportReport report = run(twoCompanies(), false);

		assertThat(report.companiesUpdated()).isEqualTo(1);
		assertThat(company("Acme")).containsEntry("source", "MANUAL").containsEntry("status", "PAUSED");
	}

	@Test
	void missingFileIsReported() {
		assertThatExceptionOfType(TrackerFileException.class)
			.isThrownBy(() -> service("no-such-file.xlsx").importTracker(true))
			.satisfies(ex -> assertThat(ex.reason()).isEqualTo(TrackerFileException.Reason.MISSING));
	}

	private static TrackerFixture twoCompanies() {
		return new TrackerFixture().heat("Acme", 8.5, "Target Immediately", "Raised Series C")
			.research("Acme", "9/10 – Immediate", "Remote-First", "Target Immediately")
			.research("Globex", "5/10 – 6–12 months", "Hybrid", "Early Signal");
	}

	private ImportReport run(TrackerFixture fixture, boolean dryRun) {
		return service(fixture.writeTo(folder.resolve("tracker.xlsx")).getFileName().toString()).importTracker(dryRun);
	}

	private TrackerImportService service(String path) {
		PathSettings paths = new PathSettings(folder.toString(), path, "a", "r", "c", ".", "o", "w", "b", null);
		return new TrackerImportService(paths, new TrackerWorkbookReader(), repository,
				transaction);
	}

	private Map<String, Object> company(String name) {
		return jdbcClient.sql("SELECT * FROM company WHERE name = :name").param("name", name).query().singleRow();
	}

	private long signalCount() {
		return jdbcClient.sql("SELECT count(*) FROM company_signal").query(Long.class).single();
	}

	/** Includes ctid, the physical row version, which changes on every write. */
	private List<Map<String, Object>> allRows() {
		return jdbcClient.sql("""
				SELECT c.ctid::text AS company_version, s.ctid::text AS signal_version, c.*, s.description
				FROM company c LEFT JOIN company_signal s ON s.company_id = c.id
				ORDER BY c.id, s.id
				""").query().listOfRows();
	}

}
