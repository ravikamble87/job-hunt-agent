package com.jobhuntagent.app.tracker;

import java.util.List;

/** Everything read from the workbook, including what could not be used and why. */
record TrackerContent(int rowsRead, List<TrackerCompany> companies, List<SkippedRow> skippedRows,
		List<UnparsableCell> unparsableCells, List<List<String>> possibleDuplicates) {

	/** {@code row} is the row number shown in Excel. */
	record SkippedRow(String sheet, int row, String reason) {
	}

	/** The cell was left out, but the rest of its row was used. */
	record UnparsableCell(String sheet, int row, String column, String value, String reason) {
	}

}
