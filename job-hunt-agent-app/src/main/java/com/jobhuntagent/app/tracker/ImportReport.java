package com.jobhuntagent.app.tracker;

import java.util.List;

import com.jobhuntagent.app.tracker.TrackerContent.SkippedRow;
import com.jobhuntagent.app.tracker.TrackerContent.UnparsableCell;

/**
 * What an import did, or would do when {@code dryRun} is true. Rows are counted over both
 * sheets, so a company listed in both counts as two rows but one insert or update.
 */
record ImportReport(boolean dryRun, int rowsRead, int companiesInserted, int companiesUpdated, int companiesUnchanged,
		int signalsAdded, List<SkippedRow> skippedRows, List<UnparsableCell> unparsableCells,
		List<List<String>> possibleDuplicates) {
}
