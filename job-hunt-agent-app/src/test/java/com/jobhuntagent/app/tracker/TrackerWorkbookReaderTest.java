package com.jobhuntagent.app.tracker;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

import com.jobhuntagent.app.tracker.TrackerContent.SkippedRow;
import com.jobhuntagent.app.tracker.TrackerContent.UnparsableCell;
import com.jobhuntagent.app.tracker.TrackerFileException.Reason;
import com.jobhuntagent.domain.CompanyBucket;
import com.jobhuntagent.domain.RemoteModel;
import com.jobhuntagent.domain.SmartCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.tuple;

class TrackerWorkbookReaderTest {

	private final TrackerWorkbookReader reader = new TrackerWorkbookReader();

	@TempDir
	private Path folder;

	@Test
	void mergesBothSheetsIntoOneCompany() {
		TrackerContent content = read(new TrackerFixture()
			.heatRow(1, "Acme Pay", "FinTech", "Raised Series C", "Opened a Pune office", "—", "", "New CTO",
					"Not imported", 8, "Target Immediately", "Yes", "https://example.com/news", "Some notes")
			.research("ACME  Pay ", "9/10 – Immediate", "Hybrid-Friendly (Pune)", "Monitor Closely"));

		assertThat(content.rowsRead()).isEqualTo(2);
		assertThat(content.skippedRows()).isEmpty();
		assertThat(content.unparsableCells()).isEmpty();
		assertThat(content.companies()).containsExactly(new TrackerCompany("Acme Pay", "FinTech",
				RemoteModel.HYBRID_FRIENDLY, CompanyBucket.TARGET_IMMEDIATELY, true, new BigDecimal("8"),
				new BigDecimal("9"), "Immediate", "Some notes",
				List.of(new TrackerSignal(SmartCategory.S, "Raised Series C", "https://example.com/news"),
						new TrackerSignal(SmartCategory.M, "Opened a Pune office", "https://example.com/news"),
						new TrackerSignal(SmartCategory.T, "New CTO", "https://example.com/news"))));
	}

	@Test
	void companyFoundOnlyInResearchIsKept() {
		TrackerContent content = read(new TrackerFixture().research("Globex", "5/10", "—", "Early Signal"));

		assertThat(content.companies()).singleElement().satisfies(company -> {
			assertThat(company.name()).isEqualTo("Globex");
			assertThat(company.hiringProbability()).isEqualByComparingTo("5");
			assertThat(company.hiringTimeline()).isNull();
			assertThat(company.hiddenGem()).isNull();
			assertThat(company.signals()).isEmpty();
		});
	}

	@Test
	void timelineInTheSignalScoreIsUsedWhenResearchHasNone() {
		TrackerContent content = read(new TrackerFixture().heat("Acme", "8 - immediate", "Early Signal", "Funding"));

		assertThat(content.companies()).singleElement().satisfies(company -> {
			assertThat(company.signalScore()).isEqualByComparingTo("8");
			assertThat(company.hiringTimeline()).isEqualTo("immediate");
		});
	}

	@Test
	void unclearCellsAreReportedAndLeftEmpty() {
		TrackerContent content = read(new TrackerFixture().heat("Acme", "high", "Soon", "Funding")
			.research("Acme", "8/10 if funded", "Hybrid", "Early Signal"));

		assertThat(content.unparsableCells()).extracting(UnparsableCell::sheet, UnparsableCell::row,
				UnparsableCell::column, UnparsableCell::value)
			.containsExactly(tuple("Company Heat Signals", 4, "Signal Score", "high"),
					tuple("Company Heat Signals", 4, "Priority tier", "Soon"),
					tuple("Deep Company Research", 3, "Hiring probability", "8/10 if funded"),
					tuple("Deep Company Research", 3, "Remote model", "Hybrid"));
		assertThat(content.companies()).singleElement().satisfies(company -> {
			assertThat(company.signalScore()).isNull();
			assertThat(company.hiringProbability()).isNull();
			assertThat(company.remoteModel()).isNull();
			// Heat Signals has no usable tier, so the one from Deep Company Research counts.
			assertThat(company.bucket()).isEqualTo(CompanyBucket.EARLY_SIGNAL);
		});
	}

	@Test
	void rowsWithoutANameAndRepeatedNamesAreSkippedWithTheReason() {
		TrackerContent content = read(new TrackerFixture().heat("Acme", 8, "Early Signal", "Funding")
			.heat(null, 8, "Early Signal", "Funding")
			.heat(" acme", 3, "Early Signal", "Something else"));

		assertThat(content.rowsRead()).isEqualTo(3);
		assertThat(content.skippedRows()).containsExactly(
				new SkippedRow("Company Heat Signals", 5, "no company name"),
				new SkippedRow("Company Heat Signals", 6, "same company as row 4"));
		assertThat(content.companies()).singleElement()
			.satisfies(company -> assertThat(company.signalScore()).isEqualByComparingTo("8"));
	}

	@Test
	void similarNamesInDifferentSheetsAreReportedButNotMerged() {
		TrackerContent content = read(new TrackerFixture().heat("Globex – Pune", 8, "Early Signal", "Funding")
			.heat("Initech – Pune", 8, "Early Signal", "Funding")
			.research("Globex", "8/10", "—", "Early Signal"));

		assertThat(content.companies()).hasSize(3);
		assertThat(content.possibleDuplicates()).containsExactly(List.of("Globex – Pune", "Globex"));
	}

	@Test
	void missingFileIsReported() {
		assertFails(folder.resolve("missing.xlsx"), Reason.MISSING, "Tracker file not found");
	}

	// Only Windows enforces file locks; elsewhere the read would simply succeed.
	@Test
	@EnabledOnOs(OS.WINDOWS)
	void lockedFileIsReported() throws IOException {
		Path file = new TrackerFixture().writeTo(folder.resolve("tracker.xlsx"));

		try (FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE)) {
			channel.lock();
			assertFails(file, Reason.LOCKED, "probably locked");
		}
	}

	// Runs on every system: a folder cannot be read as a file either.
	@Test
	void unreadableFileIsReportedAsLocked() {
		assertFails(folder, Reason.LOCKED, "cannot be read");
	}

	@Test
	void fileThatIsNotAWorkbookIsReported() throws IOException {
		Path file = Files.writeString(folder.resolve("tracker.xlsx"), "not a workbook");

		assertFails(file, Reason.INVALID, "Not a readable Excel workbook");
	}

	@Test
	void missingSheetIsReported() {
		TrackerFixture fixture = new TrackerFixture();
		fixture.workbook().removeSheetAt(1);

		assertFails(fixture.writeTo(folder.resolve("tracker.xlsx")), Reason.INVALID, "Deep Company Research");
	}

	@Test
	void missingColumnIsReported() {
		TrackerFixture fixture = new TrackerFixture();
		fixture.workbook().getSheetAt(0).getRow(2).getCell(9).setCellValue("Something else");

		assertFails(fixture.writeTo(folder.resolve("tracker.xlsx")), Reason.INVALID, "Column 'Signal Score'");
	}

	@Test
	void readingDoesNotChangeTheFile() throws IOException {
		Path file = new TrackerFixture().heat("Acme", 8, "Early Signal", "Funding")
			.writeTo(folder.resolve("tracker.xlsx"));
		byte[] before = Files.readAllBytes(file);

		reader.read(file);

		assertThat(file).hasBinaryContent(before);
		assertThat(folder).isDirectoryNotContaining(path -> !path.equals(file));
	}

	private TrackerContent read(TrackerFixture fixture) {
		return reader.read(fixture.writeTo(folder.resolve("tracker.xlsx")));
	}

	private void assertFails(Path file, Reason reason, String message) {
		assertThatExceptionOfType(TrackerFileException.class).isThrownBy(() -> reader.read(file))
			.withMessageContaining(message)
			.satisfies(ex -> assertThat(ex.reason()).isEqualTo(reason));
	}

}
