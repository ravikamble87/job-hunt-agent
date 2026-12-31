package com.jobhuntagent.app.sweep;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jobhuntagent.domain.ClaimStatus;
import com.jobhuntagent.domain.JobDecision;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.stereotype.Component;

/** Writes lists as Excel, CSV or JSON. Text from a portal never becomes a formula. */
@Component
class JobFileWriter {

	enum Format {

		XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"), CSV("text/csv;charset=UTF-8"),
		JSON("application/json");

		private final String mediaType;

		Format(String mediaType) {
			this.mediaType = mediaType;
		}

		String mediaType() {
			return mediaType;
		}

	}

	/** {@code width} is in characters. {@code isPrivate}: left out of a list that is safe to share. */
	record Column<T>(String heading, int width, boolean isPrivate, Function<T, Object> value) {
	}

	static final List<Column<JobExportRow>> JOB_COLUMNS = List.of(
			new Column<>("Points", 8, false, JobExportRow::score),
			new Column<>("Title", 45, false, JobExportRow::title),
			new Column<>("Company", 30, false, JobExportRow::company),
			new Column<>("Place", 25, false, JobExportRow::location),
			new Column<>("Experience", 14, false, JobExportRow::experience),
			new Column<>("Website", 12, false, JobExportRow::portal),
			new Column<>("Link", 40, false, JobExportRow::url),
			new Column<>("First seen", 12, false, JobExportRow::firstSeen),
			new Column<>("Where to apply", 20, false, job -> (job.applyHere() == null) ? null
					: job.applyHere() ? "On the website" : "At the company"),
			new Column<>("Applied", 16, false, job -> applied(job.claimStatus())),
			new Column<>("Applied through", 16, false, JobExportRow::claimedOn),
			new Column<>("Applied on", 12, false, JobExportRow::appliedOn),
			new Column<>("My choice", 14, true, job -> choice(job.decision())),
			new Column<>("Why these points", 60, true, job -> String.join("; ", job.reasons())),
			new Column<>("Note", 50, true, JobExportRow::manualReason));

	private final JsonMapper jsonMapper;

	JobFileWriter(JsonMapper jsonMapper) {
		this.jsonMapper = jsonMapper;
	}

	static String applied(ClaimStatus status) {
		return switch (status) {
			case null -> null;
			case APPLIED -> "Yes";
			case RESERVED -> "Just now";
			case UNCONFIRMED -> "Not sure";
		};
	}

	private static String choice(JobDecision decision) {
		return switch (decision) {
			case null -> null;
			case CHOSEN -> "Ticked";
			case REJECTED -> "Not interested";
		};
	}

	byte[] write(List<JobExportRow> jobs, Format format, boolean safeToShare) {
		List<Column<JobExportRow>> columns = JOB_COLUMNS.stream()
			.filter(column -> !safeToShare || !column.isPrivate())
			.toList();
		return switch (format) {
			case XLSX -> excel(columns, jobs);
			case CSV -> csv(columns, jobs);
			case JSON -> json(columns, jobs);
		};
	}

	/** Adds a sheet with a line of headings that stays visible and has filters. */
	<T> void addSheet(Workbook workbook, String name, List<Column<T>> columns, List<T> lines) {
		Font bold = workbook.createFont();
		bold.setBold(true);
		CellStyle heading = workbook.createCellStyle();
		heading.setFont(bold);
		CellStyle date = workbook.createCellStyle();
		date.setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd"));
		// Otherwise Excel would turn the text into a formula when somebody edits the cell.
		CellStyle plainText = workbook.createCellStyle();
		plainText.setQuotePrefixed(true);

		Sheet sheet = workbook.createSheet(name);
		Row first = sheet.createRow(0);
		for (int i = 0; i < columns.size(); i++) {
			Cell cell = first.createCell(i);
			cell.setCellValue(columns.get(i).heading());
			cell.setCellStyle(heading);
			// Not measured from the content: that needs fonts, which a server may not have.
			sheet.setColumnWidth(i, columns.get(i).width() * 256);
		}
		for (T line : lines) {
			Row row = sheet.createRow(sheet.getLastRowNum() + 1);
			for (int i = 0; i < columns.size(); i++) {
				switch (columns.get(i).value().apply(line)) {
					case null -> {
					}
					case Number number -> row.createCell(i).setCellValue(number.doubleValue());
					case LocalDate day -> {
						Cell cell = row.createCell(i);
						cell.setCellValue(day);
						cell.setCellStyle(date);
					}
					case Object other -> {
						String text = other.toString();
						int longest = SpreadsheetVersion.EXCEL2007.getMaxTextLength();
						Cell cell = row.createCell(i);
						cell.setCellValue((text.length() > longest) ? text.substring(0, longest) : text);
						if (looksLikeFormula(text)) {
							cell.setCellStyle(plainText);
						}
					}
				}
			}
		}
		sheet.createFreezePane(0, 1);
		sheet.setAutoFilter(new CellRangeAddress(0, lines.size(), 0, columns.size() - 1));
	}

	private byte[] excel(List<Column<JobExportRow>> columns, List<JobExportRow> jobs) {
		try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			addSheet(workbook, "Jobs", columns, jobs);
			workbook.write(out);
			return out.toByteArray();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static byte[] csv(List<Column<JobExportRow>> columns, List<JobExportRow> jobs) {
		// Without the mark at the start, Excel shows other letters than A to Z wrongly.
		StringBuilder text = new StringBuilder("\uFEFF");
		text.append(columns.stream().map(column -> quoted(column.heading())).collect(Collectors.joining(","))).append("\r\n");
		for (JobExportRow job : jobs) {
			text.append(columns.stream().map(column -> quoted(column.value().apply(job))).collect(Collectors.joining(",")))
				.append("\r\n");
		}
		return text.toString().getBytes(StandardCharsets.UTF_8);
	}

	private static String quoted(Object value) {
		if (value == null) {
			return "";
		}
		String text = value.toString();
		// CSV has no types, so only a sign in front keeps a program from calculating it.
		String safe = (value instanceof String && looksLikeFormula(text)) ? "'" + text : text;
		return '"' + safe.replace("\"", "\"\"") + '"';
	}

	private static boolean looksLikeFormula(String text) {
		return !text.isEmpty() && "=+-@\t\r\n".indexOf(text.charAt(0)) >= 0;
	}

	private byte[] json(List<Column<JobExportRow>> columns, List<JobExportRow> jobs) {
		List<Map<String, Object>> lines = jobs.stream().map(job -> {
			Map<String, Object> line = new LinkedHashMap<>();
			columns.forEach(column -> line.put(column.heading(), column.value().apply(job)));
			return line;
		}).toList();
		return jsonMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(lines);
	}

}
