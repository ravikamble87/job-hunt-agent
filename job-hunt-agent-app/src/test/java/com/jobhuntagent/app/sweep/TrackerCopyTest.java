package com.jobhuntagent.app.sweep;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;

import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.PathSettings;
import com.jobhuntagent.app.sweep.ApplicationClaims.Application;
import com.jobhuntagent.domain.AppliedBy;
import com.jobhuntagent.domain.ClaimStatus;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

class TrackerCopyTest {

	/** Already the 19th in India. */
	private static final Instant NOW = Instant.parse("2026-12-18T19:30:00Z");

	@TempDir
	private Path privateFolder;

	private final JobPostings postings = Mockito.mock(JobPostings.class);

	private final ApplicationClaims claims = Mockito.mock(ApplicationClaims.class);

	private Path tracker;

	private Path copies;

	@BeforeEach
	void prepare() throws IOException {
		tracker = privateFolder.resolve("tracker.xlsx");
		copies = privateFolder.resolve("output/tracker-copies");
		writeTracker("Companies");
		given(postings.findAllForExport()).willReturn(List.of(new JobExportRow(9, "Java Lead", "Globex", "Pune", null, "alpha",
				"https://example.com/1", LocalDate.of(2026, 12, 18), true, null, null, null, null, List.of("fits"), null)));
		given(claims.findAll()).willReturn(List.of(new Application(LocalDate.of(2026, 12, 17), "initech", "java lead", "alpha",
				ClaimStatus.APPLIED, AppliedBy.IMPORT, null)));
	}

	@Test
	void theCopyHasTheOldSheetsAndTheNewOnes() throws Exception {
		byte[] before = Files.readAllBytes(tracker);

		Path copy = copy(tracker).write();

		assertThat(copy).isEqualTo(copies.resolve("tracker-copy-2026-12-19.xlsx"));
		assertThat(Files.readAllBytes(tracker)).isEqualTo(before);
		try (XSSFWorkbook workbook = open(copy)) {
			assertThat(workbook).extracting(Sheet::getSheetName).containsExactly("Companies", "Jobs", "Applications");
			Sheet companies = workbook.getSheet("Companies");
			assertThat(companies.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Initech");
			assertThat(companies.getRow(0).getCell(1).getCellFormula()).isEqualTo("1+2");
			assertThat(companies.getColumnWidth(0)).isEqualTo(5000);
			assertThat(workbook.getSheet("Jobs").getRow(1).getCell(1).getStringCellValue()).isEqualTo("Java Lead");
			assertThat(workbook.getSheet("Applications").getRow(1).getCell(5).getStringCellValue()).isEqualTo("Before the app");
		}
	}

	@Test
	void sheetsOfTheUserKeepTheirNames() throws Exception {
		writeTracker("jobs");

		try (XSSFWorkbook workbook = open(copy(tracker).write())) {
			assertThat(workbook).extracting(Sheet::getSheetName).containsExactly("jobs", "Jobs (app)", "Applications");
		}
	}

	@Test
	void theLastFourteenDaysAreKeptAndOtherFilesToo() throws Exception {
		Files.createDirectories(copies);
		for (int day = 1; day <= 15; day++) {
			Files.createFile(copies.resolve("tracker-copy-2026-12-%02d.xlsx".formatted(day)));
		}
		Files.createFile(copies.resolve("my own notes.xlsx"));

		copy(tracker).write();
		// The same day again replaces the file and removes nothing more.
		copy(tracker).write();

		try (Stream<Path> files = Files.list(copies)) {
			assertThat(files.map(file -> file.getFileName().toString())).hasSize(TrackerCopy.KEPT + 1)
				.contains("my own notes.xlsx", "tracker-copy-2026-12-19.xlsx", "tracker-copy-2026-12-03.xlsx")
				.doesNotContain("tracker-copy-2026-12-02.xlsx", "unfinished.tmp");
		}
	}

	@Test
	void theRunGoesOnWithoutACopy() throws Exception {
		RunEvents events = Mockito.mock(RunEvents.class);
		copy(privateFolder.resolve("missing.xlsx")).writeAfterRun(events);
		verify(events).say(contains("I cannot find your tracker"));

		Files.writeString(tracker, "not a workbook");
		copy(tracker).writeAfterRun(events);
		verify(events).say(contains("Something went wrong"));

		writeTracker("Companies");
		copy(tracker).writeAfterRun(events);
		verify(events).say(startsWith("I wrote a fresh copy"));
	}

	@Test
	void aCopyThatCannotBeReplacedIsReported() throws Exception {
		// Stands for a file that is open in Excel, which only Windows refuses to replace.
		Files.createDirectories(copies.resolve("tracker-copy-2026-12-19.xlsx/inside"));

		assertThatExceptionOfType(TrackerCopy.NotWrittenException.class).isThrownBy(() -> copy(tracker).write())
			.withMessageContaining("open in Excel");
	}

	@Test
	void theTrackerIsNeverReplacedByItsCopy() throws Exception {
		Files.createDirectories(copies);
		Path inside = Files.move(tracker, copies.resolve("tracker-copy-2026-12-19.xlsx"));
		byte[] before = Files.readAllBytes(inside);

		assertThatExceptionOfType(TrackerCopy.NotWrittenException.class).isThrownBy(() -> copy(inside).write())
			.withMessageContaining("move it");
		assertThat(Files.readAllBytes(inside)).isEqualTo(before);
	}

	private TrackerCopy copy(Path original) {
		PathSettings paths = new PathSettings(privateFolder.toString(), original.toString(), "accelerators", "resume.pdf",
				"answers.yaml", ".", "output", "agent-work", "chrome-profile", null);
		return new TrackerCopy(paths, postings, claims, new JobFileWriter(new JsonMapper()),
				Clock.fixed(NOW, ZoneOffset.UTC));
	}

	private void writeTracker(String sheetName) throws IOException {
		try (XSSFWorkbook workbook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(tracker)) {
			Sheet sheet = workbook.createSheet(sheetName);
			sheet.setColumnWidth(0, 5000);
			sheet.createRow(0).createCell(0).setCellValue("Initech");
			sheet.getRow(0).createCell(1).setCellFormula("1+2");
			workbook.write(out);
		}
	}

	private static XSSFWorkbook open(Path file) throws IOException {
		try (InputStream in = Files.newInputStream(file)) {
			return new XSSFWorkbook(in);
		}
	}

}
