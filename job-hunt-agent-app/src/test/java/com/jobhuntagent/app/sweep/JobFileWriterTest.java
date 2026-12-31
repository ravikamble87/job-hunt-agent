package com.jobhuntagent.app.sweep;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import com.jobhuntagent.app.sweep.JobFileWriter.Format;
import com.jobhuntagent.domain.ClaimStatus;
import com.jobhuntagent.domain.JobDecision;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class JobFileWriterTest {

	private static final JobExportRow JOB = new JobExportRow(9, "=HYPERLINK(\"x\")", "Globex, \"Pune\"", "Pün\ne", null,
			"alpha", "https://example.com/1", LocalDate.of(2026, 12, 18), true, ClaimStatus.APPLIED, "alpha",
			LocalDate.of(2026, 12, 19), JobDecision.CHOSEN, List.of("+3 level: Lead", "secret reason"), "secret note");

	private static final JobExportRow EMPTY = new JobExportRow(null, "Java Lead", "Initech", null, null, "alpha",
			"https://example.com/2", LocalDate.of(2026, 12, 18), null, null, null, null, null, List.of(), null);

	private final JsonMapper jsonMapper = new JsonMapper();

	private final JobFileWriter writer = new JobFileWriter(jsonMapper);

	@Test
	void excelHasTypesAndNoFormulas() throws IOException {
		try (XSSFWorkbook workbook = open(writer.write(List.of(JOB, EMPTY), Format.XLSX, false))) {
			Row row = workbook.getSheet("Jobs").getRow(1);

			assertThat(row.getCell(0).getNumericCellValue()).isEqualTo(9);
			assertThat(row.getCell(1).getCellType()).isEqualTo(CellType.STRING);
			assertThat(row.getCell(1).getStringCellValue()).isEqualTo(JOB.title());
			assertThat(row.getCell(1).getCellStyle().getQuotePrefixed()).isTrue();
			assertThat(row.getCell(11).getLocalDateTimeCellValue().toLocalDate()).isEqualTo(JOB.appliedOn());
			assertThat(workbook.getSheet("Jobs").getRow(2).getCell(0)).isNull();
		}
	}

	@Test
	void textThatIsTooLongForACellIsCut() throws IOException {
		JobExportRow job = new JobExportRow(1, "x".repeat(40_000), "Globex", null, null, "alpha", "https://example.com/1",
				LocalDate.of(2026, 12, 18), null, null, null, null, null, List.of(), null);

		try (XSSFWorkbook workbook = open(writer.write(List.of(job), Format.XLSX, false))) {
			assertThat(workbook.getSheet("Jobs").getRow(1).getCell(1).getStringCellValue()).hasSize(32_767);
		}
	}

	@Test
	void csvIsQuotedAndHasNoFormulas() {
		String text = new String(writer.write(List.of(JOB, EMPTY), Format.CSV, false), StandardCharsets.UTF_8);

		assertThat(text).startsWith("\uFEFF\"Points\",\"Title\"")
			.contains("\"9\",\"'=HYPERLINK(\"\"x\"\")\",\"Globex, \"\"Pune\"\"\",\"Pün\ne\",,\"alpha\"")
			.contains("\"'+3 level: Lead; secret reason\"")
			.contains("\r\n,\"Java Lead\"");
	}

	@Test
	void jsonHasTheSameColumns() {
		JsonNode jobs = jsonMapper.readTree(writer.write(List.of(JOB, EMPTY), Format.JSON, false));

		assertThat(jobs.get(0).get("Points").asInt()).isEqualTo(9);
		assertThat(jobs.get(0).get("Title").asString()).isEqualTo(JOB.title());
		assertThat(jobs.get(0).get("Applied on").asString()).isEqualTo("2026-12-19");
		assertThat(jobs.get(1).get("Applied").isNull()).isTrue();
	}

	@ParameterizedTest
	@EnumSource
	void safeToShareLeavesOutWhatIsPrivate(Format format) throws IOException {
		assertThat(text(format, false)).contains("secret reason", "secret note", "Ticked");
		assertThat(text(format, true)).contains("Globex", "2026-12-19").doesNotContain("secret", "Ticked", "My choice");
	}

	private String text(Format format, boolean safeToShare) throws IOException {
		byte[] file = writer.write(List.of(JOB), format, safeToShare);
		if (format != Format.XLSX) {
			return new String(file, StandardCharsets.UTF_8);
		}
		StringBuilder text = new StringBuilder();
		try (XSSFWorkbook workbook = open(file)) {
			DataFormatter formatter = new DataFormatter();
			workbook.getSheet("Jobs").forEach(row -> row.forEach(cell -> text.append(formatter.formatCellValue(cell)).append('\n')));
		}
		return text.toString();
	}

	private static XSSFWorkbook open(byte[] file) throws IOException {
		return new XSSFWorkbook(new ByteArrayInputStream(file));
	}

}
