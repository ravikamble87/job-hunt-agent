package com.jobhuntagent.app.tracker;

import java.nio.file.Path;

import com.jobhuntagent.app.tracker.CompanyImportRepository.UpsertResult;
import com.jobhuntagent.app.tracker.TrackerFileException.Reason;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/** Imports the tracker: all of it or, on any error, none of it. */
@Service
class TrackerImportService {

	private final TrackerProperties properties;

	private final TrackerWorkbookReader reader;

	private final CompanyImportRepository repository;

	private final TransactionOperations transaction;

	TrackerImportService(TrackerProperties properties, TrackerWorkbookReader reader, CompanyImportRepository repository,
			TransactionOperations transaction) {
		this.properties = properties;
		this.reader = reader;
		this.repository = repository;
		this.transaction = transaction;
	}

	ImportReport importTracker(boolean dryRun) {
		if (properties.xlsxPath() == null || properties.xlsxPath().isBlank()) {
			throw new TrackerFileException(Reason.MISSING, "TRACKER_XLSX_PATH is not set");
		}
		// Read before the transaction starts, so no connection is held during file work.
		TrackerContent content = reader.read(Path.of(properties.xlsxPath()));
		return transaction.execute(status -> {
			// A dry run does the same writes and undoes them, so its report cannot differ from
			// what a real import would do.
			if (dryRun) {
				status.setRollbackOnly();
			}
			return write(content, dryRun);
		});
	}

	private ImportReport write(TrackerContent content, boolean dryRun) {
		int inserted = 0;
		int updated = 0;
		int unchanged = 0;
		int signalsAdded = 0;
		for (TrackerCompany company : content.companies()) {
			UpsertResult result = repository.upsert(company);
			switch (result.outcome()) {
				case INSERTED -> inserted++;
				case UPDATED -> updated++;
				case UNCHANGED -> unchanged++;
			}
			for (TrackerSignal signal : company.signals()) {
				if (repository.addSignal(result.companyId(), signal)) {
					signalsAdded++;
				}
			}
		}
		return new ImportReport(dryRun, content.rowsRead(), inserted, updated, unchanged, signalsAdded,
				content.skippedRows(), content.unparsableCells(), content.possibleDuplicates());
	}

}
