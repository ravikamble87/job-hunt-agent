package com.jobhuntagent.app.tracker;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.locks.ReentrantLock;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.settings.PathSettings;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import org.springframework.stereotype.Component;

/**
 * Uses the tracker of the user as the form: every sheet, column and row of it stays, and the rows
 * of the app come below, in the same style. The formulas of the overview sheets then count them too.
 */
@Component
class TrackerExporter implements Exporter {

	private static final String NAME = "Job_Search_Tracker_";

	private static final int MOST_HEADING_ROWS = 20;

	/** Cells that say which row is about the same thing; such a row is not added a second time. */
	private record Part(String sheet, List<String> key, List<Map<String, Object>> rows) {
	}

	private final Path tracker;

	private final Path folder;

	private final ExportRows rows;

	private final Clock clock;

	/** For the file, not for data. */
	private final ReentrantLock lock = new ReentrantLock();

	TrackerExporter(PathSettings paths, ExportRows rows, Clock clock) {
		this.tracker = paths.trackerFile();
		this.folder = paths.outputFolder();
		this.rows = rows;
		this.clock = clock;
	}

	@Override
	public Path export() throws NotExportedException {
		lock.lock();
		try {
			if (tracker.startsWith(folder)) {
				throw new NotExportedException("Your tracker is in the folder of the exports. Please move it.", null);
			}
			byte[] original = read();
			byte[] filled;
			// From memory, so that POI has no file it could save into.
			try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(original));
					ByteArrayOutputStream out = new ByteArrayOutputStream()) {
				fill(workbook);
				workbook.setForceFormulaRecalculation(true);
				workbook.write(out);
				filled = out.toByteArray();
			}
			check(original, filled);
			Path file = folder.resolve(NAME + BusinessTime.dateOf(clock.instant()) + ".xlsx");
			Files.createDirectories(folder);
			Path unfinished = Files.write(folder.resolve("unfinished.tmp"), filled);
			replace(unfinished, file);
			return file;
		}
		// POI reports a damaged file through several unrelated runtime exceptions.
		catch (IOException | RuntimeException ex) {
			throw new NotExportedException("Something went wrong. The log file of the app has the details.", ex);
		}
		finally {
			lock.unlock();
		}
	}

	private byte[] read() throws NotExportedException {
		try {
			return Files.readAllBytes(tracker);
		}
		catch (NoSuchFileException ex) {
			throw new NotExportedException("I cannot find your tracker. Its place is in the settings file.", ex);
		}
		catch (IOException ex) {
			throw new NotExportedException("I cannot read your tracker. If it is open in another program, close it there.", ex);
		}
	}

	private void fill(Workbook workbook) throws NotExportedException {
		for (Part part : List.of(new Part("Company Heat Signals", List.of("company name"), rows.companies()),
				new Part("Role & Problem Mapping", List.of("company name"), rows.roles()),
				new Part("Contact Discovery", List.of("company name", "manager name"), rows.contacts()),
				new Part("Outreach Tracker", List.of(), rows.outreach()),
				new Part("Next Steps", List.of("action id"), rows.nextSteps()),
				new Part("Deep Company Research", List.of("company"), rows.research()))) {
			append(sheet(workbook, part.sheet()), part);
		}
	}

	/** The names start with a picture. Sheets with something behind the name, such as a date, are history. */
	private static Sheet sheet(Workbook workbook, String name) throws NotExportedException {
		for (Sheet sheet : workbook) {
			if (key(sheet.getSheetName()).equals(key(name))) {
				return sheet;
			}
		}
		throw new NotExportedException("Your tracker has no sheet \"" + name + "\".", null);
	}

	private static void append(Sheet sheet, Part part) throws NotExportedException {
		if (part.rows().isEmpty()) {
			return;
		}
		Row headings = headings(sheet, part.rows().getFirst().keySet());
		Map<String, Integer> columns = columns(headings, part.rows().getFirst().keySet());
		if (!columns.keySet().containsAll(part.key())) {
			throw new NotExportedException("I do not understand the headings of the sheet \"" + part.sheet() + "\".", null);
		}
		int last = headings.getRowNum();
		int rank = 0;
		Set<List<String>> known = new HashSet<>();
		for (int i = last + 1; i <= sheet.getLastRowNum(); i++) {
			Row row = sheet.getRow(i);
			// The first column often has numbers prepared for rows that are still empty.
			if (row == null || !hasContent(row)) {
				continue;
			}
			last = i;
			rank++;
			known.add(part.key().stream().map(name -> key(text(row.getCell(columns.get(name))))).toList());
		}
		Row pattern = (last > headings.getRowNum()) ? sheet.getRow(last) : null;
		Map<Integer, CellStyle> styles = new HashMap<>();
		int rankColumn = columns(headings, Set.of("rank")).getOrDefault("rank", -1);
		for (Map<String, Object> values : part.rows()) {
			if (!part.key().isEmpty() && !known.add(part.key().stream().map(name -> key(String.valueOf(values.get(name)))).toList())) {
				continue;
			}
			last++;
			rank++;
			Row row = (sheet.getRow(last) != null) ? sheet.getRow(last) : sheet.createRow(last);
			if (rankColumn >= 0) {
				write(row, rankColumn, rank, pattern, styles);
			}
			columns.forEach((name, column) -> write(row, column, values.get(name), pattern, styles));
		}
	}

	/** The row with the most headings that the app knows. */
	private static Row headings(Sheet sheet, Set<String> names) throws NotExportedException {
		Row best = null;
		int most = 1;
		for (int i = 0; i < MOST_HEADING_ROWS; i++) {
			int found = (sheet.getRow(i) != null) ? columns(sheet.getRow(i), names).size() : 0;
			if (found > most) {
				most = found;
				best = sheet.getRow(i);
			}
		}
		if (best == null) {
			throw new NotExportedException("I do not understand the headings of the sheet \"" + sheet.getSheetName() + "\".", null);
		}
		return best;
	}

	/** Of two names that fit a heading, the longer one counts: "company name" and not "company". */
	private static Map<String, Integer> columns(Row headings, Set<String> names) {
		Map<String, Integer> columns = new LinkedHashMap<>();
		for (Cell cell : headings) {
			String heading = key(text(cell)) + " ";
			names.stream()
				.filter(name -> heading.startsWith(name + " "))
				.max(Comparator.comparingInt(String::length))
				.ifPresent(name -> columns.putIfAbsent(name, cell.getColumnIndex()));
		}
		return columns;
	}

	private static void write(Row row, int column, Object value, Row pattern, Map<Integer, CellStyle> styles) {
		Cell cell = (row.getCell(column) != null) ? row.getCell(column) : row.createCell(column);
		cell.setCellStyle(styles.computeIfAbsent(column * 2 + ((value instanceof LocalDate) ? 1 : 0), key -> {
			Workbook workbook = row.getSheet().getWorkbook();
			CellStyle style = workbook.createCellStyle();
			if (pattern != null && pattern.getCell(column) != null) {
				style.cloneStyleFrom(pattern.getCell(column).getCellStyle());
			}
			if (value instanceof LocalDate) {
				style.setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd"));
			}
			// Otherwise Excel would turn text such as "=1+2" into a formula when somebody edits the cell.
			style.setQuotePrefixed(!(value instanceof LocalDate) && !(value instanceof Number));
			return style;
		}));
		switch (value) {
			case null -> cell.setBlank();
			case Number number -> cell.setCellValue(number.doubleValue());
			case LocalDate day -> cell.setCellValue(day);
			case Object other -> {
				String text = other.toString();
				cell.setCellValue(text.substring(0, Math.min(text.length(), SpreadsheetVersion.EXCEL2007.getMaxTextLength())));
			}
		}
	}

	private static boolean hasContent(Row row) {
		for (Cell cell : row) {
			if (cell.getColumnIndex() > 0 && !text(cell).isBlank()) {
				return true;
			}
		}
		return false;
	}

	private static String text(Cell cell) {
		if (cell == null) {
			return "";
		}
		DataFormatter formatter = new DataFormatter();
		formatter.setUseCachedValuesForFormulaCells(true);
		return (cell.getCellType() == CellType.BLANK) ? "" : formatter.formatCellValue(cell);
	}

	/** Small letters, digits and single spaces, which leaves out pictures, signs and line breaks. */
	private static String key(String text) {
		return CellText.key(text.replaceAll("[^\\p{L}\\p{N}]+", " "));
	}

	/** Reads the file once more: nothing of the user may be missing in it. */
	private static void check(byte[] original, byte[] filled) throws IOException, NotExportedException {
		Map<String, List<String>> before = content(original);
		Map<String, List<String>> after = content(filled);
		boolean complete = before.keySet().equals(after.keySet()) && before.entrySet().stream().allMatch(sheet -> {
			List<String> lines = after.get(sheet.getKey());
			return lines.size() >= sheet.getValue().size() && lines.subList(0, sheet.getValue().size()).equals(sheet.getValue());
		});
		if (!complete) {
			throw new NotExportedException("The new file did not have everything of your tracker, so I threw it away.", null);
		}
	}

	private static Map<String, List<String>> content(byte[] file) throws IOException {
		Map<String, List<String>> sheets = new TreeMap<>();
		try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(file))) {
			DataFormatter formatter = new DataFormatter();
			for (Sheet sheet : workbook) {
				List<String> lines = new ArrayList<>();
				for (Row row : sheet) {
					if (hasContent(row)) {
						StringBuilder line = new StringBuilder();
						// Formulas as formulas: their results change with the new rows.
						row.forEach(cell -> line.append(formatter.formatCellValue(cell)).append('\t'));
						lines.add(row.getRowNum() + line.toString().stripTrailing());
					}
				}
				sheets.put(sheet.getSheetName(), lines);
			}
		}
		return sheets;
	}

	/** In one step, so that a crash leaves the old file or the new one, but never half of one. */
	private static void replace(Path unfinished, Path file) throws NotExportedException {
		try {
			Files.move(unfinished, file, StandardCopyOption.ATOMIC_MOVE);
		}
		catch (IOException ex) {
			throw new NotExportedException("Today's file is probably open in Excel. Close it and try again.", ex);
		}
	}

}
