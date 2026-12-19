package com.jobhuntagent.app.tracker;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.jobhuntagent.app.tracker.TrackerFileException.Reason;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/** A sheet whose columns are found by heading, so moving or adding columns does no harm. */
class TrackerTable {

	private static final int MAX_HEADER_ROWS = 20;

	private final Sheet sheet;

	private final String name;

	private final Row headerRow;

	private final DataFormatter formatter = new DataFormatter();

	private final Map<String, Integer> columns = new HashMap<>();

	/** The header row is the first one with a cell that is exactly {@code companyHeading}. */
	TrackerTable(Sheet sheet, String name, String companyHeading, List<String> otherHeadings) {
		this.sheet = sheet;
		this.name = name;
		// Otherwise a formula cell would give its formula instead of its last result.
		this.formatter.setUseCachedValuesForFormulaCells(true);
		this.headerRow = findHeaderRow(companyHeading);
		for (String heading : otherHeadings) {
			columns.put(heading, findColumn(heading));
		}
	}

	String name() {
		return name;
	}

	List<Row> dataRows() {
		List<Row> rows = new ArrayList<>();
		for (int i = headerRow.getRowNum() + 1; i <= sheet.getLastRowNum(); i++) {
			Row row = sheet.getRow(i);
			if (row != null && !isEmpty(row)) {
				rows.add(row);
			}
		}
		return rows;
	}

	/** Trimmed text of the cell, or null when it is blank or just a dash. */
	String text(Row row, String heading) {
		String text = cellText(row.getCell(columns.get(heading)));
		return CellText.isBlank(text) ? null : text.strip();
	}

	private Row findHeaderRow(String companyHeading) {
		for (int i = 0; i < MAX_HEADER_ROWS && i <= sheet.getLastRowNum(); i++) {
			Row row = sheet.getRow(i);
			if (row == null) {
				continue;
			}
			for (Cell cell : row) {
				if (CellText.key(cellText(cell)).equals(CellText.key(companyHeading))) {
					columns.put(companyHeading, cell.getColumnIndex());
					return row;
				}
			}
		}
		throw missingColumn(companyHeading);
	}

	/** Headings carry numbering and hints around the name, so it only has to be contained. */
	private int findColumn(String heading) {
		for (Cell cell : headerRow) {
			if (CellText.key(cellText(cell)).contains(CellText.key(heading))) {
				return cell.getColumnIndex();
			}
		}
		throw missingColumn(heading);
	}

	private TrackerFileException missingColumn(String heading) {
		return new TrackerFileException(Reason.INVALID, "Column '" + heading + "' not found in sheet '" + name + "'");
	}

	private boolean isEmpty(Row row) {
		for (Cell cell : row) {
			if (!cellText(cell).isBlank()) {
				return false;
			}
		}
		return true;
	}

	private String cellText(Cell cell) {
		if (cell == null) {
			return "";
		}
		CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
		// The stored number, not the displayed one: a cell that shows "8" may hold 7.6.
		if (type == CellType.NUMERIC) {
			return BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
		}
		return formatter.formatCellValue(cell);
	}

}
