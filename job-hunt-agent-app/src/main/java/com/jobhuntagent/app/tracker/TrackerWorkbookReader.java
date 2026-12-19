package com.jobhuntagent.app.tracker;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

import com.jobhuntagent.app.tracker.TrackerFileException.Reason;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import org.springframework.stereotype.Component;

/** Reads the tracker file. It never opens the file for writing. */
@Component
class TrackerWorkbookReader {

	TrackerContent read(Path file) {
		// Copied into memory first: the file is open only briefly, POI never gets a handle it
		// could save through, and file errors stay separate from format errors.
		byte[] bytes = readBytes(file);
		try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
			TrackerParser parser = new TrackerParser();
			parser.readHeatSignals(findSheet(workbook, TrackerParser.HEAT_SIGNALS));
			parser.readDeepResearch(findSheet(workbook, TrackerParser.DEEP_RESEARCH));
			return parser.content();
		}
		catch (TrackerFileException ex) {
			throw ex;
		}
		// POI reports a damaged or foreign file through several unrelated runtime exceptions.
		catch (IOException | RuntimeException ex) {
			throw new TrackerFileException(Reason.INVALID, "Not a readable Excel workbook: " + file, ex);
		}
	}

	private static byte[] readBytes(Path file) {
		try {
			return Files.readAllBytes(file);
		}
		catch (NoSuchFileException ex) {
			throw new TrackerFileException(Reason.MISSING, "Tracker file not found: " + file, ex);
		}
		catch (IOException ex) {
			throw new TrackerFileException(Reason.LOCKED, "Tracker file cannot be read: " + file
					+ ". It is probably locked by another program; close it there and try again. Cause: "
					+ ex.getMessage(), ex);
		}
	}

	/** The real sheet names start with an emoji, so only the end of the name is compared. */
	private static Sheet findSheet(Workbook workbook, String name) {
		for (Sheet sheet : workbook) {
			if (sheet.getSheetName().strip().endsWith(name)) {
				return sheet;
			}
		}
		throw new TrackerFileException(Reason.INVALID, "Sheet not found in the tracker: " + name);
	}

}
