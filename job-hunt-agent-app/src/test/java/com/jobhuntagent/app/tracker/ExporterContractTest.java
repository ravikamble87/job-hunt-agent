package com.jobhuntagent.app.tracker;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.jobhuntagent.app.TestcontainersConfiguration;
import com.jobhuntagent.app.tracker.Exporter.NotExportedException;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** What every {@link Exporter} has to do. The headings are those of docs/tracker-mapping.md. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
abstract class ExporterContractTest {

	private static final String HEAT = "\uD83C\uDFAF Company Heat Signals";

	private static final String CONTACTS = "\uD83D\uDD0D Contact Discovery";

	private static final String OUTREACH = "\u2709\uFE0F Outreach Tracker";

	private static final String NEXT = "\uD83D\uDDD3\uFE0F Next Steps";

	@TempDir
	private Path folder;

	@Autowired
	private JdbcClient jdbcClient;

	private Path tracker;

	/** The clock says 2026-12-19 in India. */
	abstract Exporter exporter(Path tracker, Path output);

	@BeforeEach
	void prepare() throws IOException {
		clean();
		tracker = folder.resolve("tracker.xlsx");
		try (XSSFWorkbook workbook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(tracker)) {
			sheet(workbook, HEAT, "Rank|Company Name|Industry / Sector|S – Strategic Moves\n(Funding)|No. of Signals|Signal Source / URL",
					"1|Initech|Banking|Old news|1|", "2|||||");
			sheet(workbook, "\uD83D\uDCCB Role & Problem Mapping", "Rank|Company Name|Role 1 (Most Likely)|Notes / Customisation Angle");
			sheet(workbook, CONTACTS, "Rank|Company Name|Target Hiring Manager Title|Manager Name\n(if found)|Email Address|Message Sent?\n(Y/N)",
					"1|Globex|CTO|Kim Doe||No");
			sheet(workbook, OUTREACH, "Rank|Company Name|Contact Name|Channel|Signal-Based Hook|Message Subject / Opening Line|Date Sent|Current Stage");
			sheet(workbook, NEXT + " 1 Dec", "Rank|Company|Action", "1|Initech|Old");
			sheet(workbook, NEXT, "Action ID|Date|When|Company|Contact|Action|Channel|Type|Status|Draft / Notes (NOT sent)|Tracker row",
					"A-1|2026-11-30|today|Initech||Call|||Done||5");
			sheet(workbook, "\uD83E\uDDE0 Deep Company Research", "Rank|Company|2. Why attractive now|Sources");
			Sheet formulas = workbook.createSheet("\uD83D\uDCCA Pipeline Dashboard");
			formulas.createRow(0).createCell(0).setCellFormula("COUNTA('" + HEAT + "'!B2:B100)");
			workbook.write(out);
		}
	}

	@AfterEach
	void clean() {
		jdbcClient.sql("TRUNCATE action, contact, job_posting CASCADE").update();
		jdbcClient.sql("DELETE FROM company").update();
	}

	@Test
	void theRowsOfTheAppComeBelowThoseOfTheUser() throws Exception {
		company("Globex", "ACCELERATOR_0");
		// Known to the user, and one that came from the tracker itself.
		company("INITECH", "MANUAL");
		company("Umbrella", "TRACKER_IMPORT");
		long kim = contact("Kim Doe");
		long lee = contact("=Lee");
		action(kim, "SENT", "DATE '2026-12-18' + TIME '19:00'", null);
		action(lee, "PROPOSED", "NULL", null);
		byte[] before = Files.readAllBytes(tracker);

		Path file = exporter(tracker, folder.resolve("output")).export();

		assertThat(file).isEqualTo(folder.resolve("output/Job_Search_Tracker_2026-12-19.xlsx"));
		assertThat(Files.readAllBytes(tracker)).isEqualTo(before);
		assertThat(lines(file, HEAT)).containsExactly("Rank|Company Name|Industry / Sector|S – Strategic Moves\n(Funding)|No. of Signals|Signal Source / URL",
				"1|Initech|Banking|Old news|1", "2|Globex|FinTech|New office|1|https://example.com/news");
		assertThat(lines(file, CONTACTS)).contains("1|Globex|CTO|Kim Doe||No", "2|Globex|Recruiter|=Lee||No").hasSize(3);
		assertThat(lines(file, OUTREACH)).last().isEqualTo("1|Globex|Kim Doe|Email|Java Lead|Hello|2026-12-19|Sent");
		assertThat(lines(file, NEXT)).hasSize(4).contains("A-1|2026-11-30|today|Initech||Call|||Done||5");
		assertThat(lines(file, NEXT).getLast()).startsWith("JHA-").contains("|Globex|=Lee|Write about: ", "|To do|Hello");
		assertThat(lines(file, NEXT + " 1 Dec")).hasSize(2);
		try (XSSFWorkbook workbook = open(file)) {
			assertThat(workbook.getSheetAt(workbook.getNumberOfSheets() - 1).getRow(0).getCell(0).getCellFormula()).contains("COUNTA");
			// Not a formula, although it looks like one.
			assertThat(workbook.getSheet(CONTACTS).getRow(3).getCell(3).getCellStyle().getQuotePrefixed()).isTrue();
		}
	}

	/** Hidden from the screen, but not from the file. */
	@Test
	void whatIsArchivedStaysInTheFile() throws Exception {
		action(contact("Lee"), "CLOSED", "now()", "now()");

		assertThat(lines(exporter(tracker, folder.resolve("output")).export(), OUTREACH)).last().asString().endsWith("|Closed");
	}

	@Test
	void theFilesOfOtherDaysStay() throws Exception {
		Path old = folder.resolve("output/Job_Search_Tracker_2026-01-01.xlsx");
		Files.createDirectories(old.getParent());
		Files.writeString(old, "old");

		exporter(tracker, folder.resolve("output")).export();
		exporter(tracker, folder.resolve("output")).export();

		assertThat(old).hasContent("old");
		try (var files = Files.list(old.getParent())) {
			assertThat(files).hasSize(2);
		}
	}

	@Test
	void aProblemIsASentenceForTheUser() throws Exception {
		Exporter exporter = exporter(tracker, folder.resolve("output"));
		// Stands for a file that is open in Excel, which only Windows refuses to replace.
		Files.createDirectories(folder.resolve("output/Job_Search_Tracker_2026-12-19.xlsx/inside"));
		assertThatExceptionOfType(NotExportedException.class).isThrownBy(exporter::export).withMessageContaining("open in Excel");

		Files.writeString(tracker, "not a workbook");
		assertThatExceptionOfType(NotExportedException.class).isThrownBy(exporter::export).withMessageContaining("went wrong");
		Files.delete(tracker);
		assertThatExceptionOfType(NotExportedException.class).isThrownBy(exporter::export).withMessageContaining("cannot find");
	}

	/** Otherwise the export of that day would replace it. */
	@Test
	void theTrackerIsNeverInTheFolderOfTheExports() {
		assertThatExceptionOfType(NotExportedException.class).isThrownBy(() -> exporter(tracker, folder).export())
			.withMessageContaining("move it");
	}

	private void company(String name, String source) {
		jdbcClient.sql("""
				WITH c AS (INSERT INTO company (name, segment, source) VALUES (:name, 'FinTech', :source) RETURNING id)
				INSERT INTO company_signal (company_id, smart_category, description, source_url)
				SELECT id, 'S', 'New office', 'https://example.com/news' FROM c
				""").param("name", name).param("source", source).update();
	}

	private long contact(String name) {
		return jdbcClient.sql("""
				INSERT INTO contact (name, role, company, source, created_at, updated_at)
				VALUES (:name, 'Recruiter', 'Globex', 'LINKEDIN_SEARCH', now(), now()) RETURNING id
				""").param("name", name).query(Long.class).single();
	}

	private void action(long contact, String status, String sentAt, String archivedAt) {
		jdbcClient.sql("""
				WITH job AS (
				    INSERT INTO job_posting (portal, external_id, url, title, company, fingerprint)
				    VALUES ('alpha', :contact, 'https://alpha.example.com/1', 'Java Lead', 'Globex', 'globex|lead|') RETURNING id
				), added AS (
				    INSERT INTO action (type, status, contact_id, draft_text, created_at, updated_at, sent_at, archived_at)
				    VALUES ('EMAIL', :status, CAST(:contact AS bigint), 'Hello', now(), now(), %s, %s) RETURNING id
				)
				INSERT INTO action_job (action_id, job_id, kind) SELECT added.id, job.id, 'OUTREACH' FROM added, job
				""".formatted(sentAt, archivedAt)).param("contact", String.valueOf(contact)).param("status", status).update();
	}

	private static void sheet(XSSFWorkbook workbook, String name, String... lines) {
		Sheet sheet = workbook.createSheet(name);
		sheet.createRow(0).createCell(0).setCellValue("A title");
		for (int i = 0; i < lines.length; i++) {
			Row row = sheet.createRow(i + 1);
			String[] cells = lines[i].split("\\|", -1);
			for (int j = 0; j < cells.length; j++) {
				if (!cells[j].isEmpty()) {
					row.createCell(j).setCellValue(cells[j]);
				}
			}
		}
	}

	/** Without the title; empty cells at the end are left out. */
	private static List<String> lines(Path file, String name) throws IOException {
		List<String> lines = new ArrayList<>();
		DataFormatter formatter = new DataFormatter();
		try (XSSFWorkbook workbook = open(file)) {
			Sheet sheet = workbook.getSheet(name);
			for (int i = 1; i <= sheet.getLastRowNum(); i++) {
				StringBuilder line = new StringBuilder();
				for (int j = 0; j < sheet.getRow(i).getLastCellNum(); j++) {
					line.append(formatter.formatCellValue(sheet.getRow(i).getCell(j))).append('|');
				}
				lines.add(line.toString().replaceFirst("\\|+$", ""));
			}
		}
		return lines;
	}

	private static XSSFWorkbook open(Path file) throws IOException {
		try (InputStream in = Files.newInputStream(file)) {
			return new XSSFWorkbook(in);
		}
	}

}
