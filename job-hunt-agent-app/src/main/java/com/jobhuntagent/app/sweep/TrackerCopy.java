package com.jobhuntagent.app.sweep;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.app.settings.PathSettings;
import com.jobhuntagent.app.sweep.ApplicationClaims.Application;
import com.jobhuntagent.app.sweep.JobFileWriter.Column;
import com.jobhuntagent.domain.AppliedBy;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Component;

/**
 * Writes a copy of the user's tracker with the jobs and applications of the database added.
 * One file per day in India. The tracker itself is only read, and nothing is read back from a copy.
 */
@Component
class TrackerCopy {

	/** The message is a sentence for the user. */
	static class NotWrittenException extends Exception {

		NotWrittenException(String message, Throwable cause) {
			super(message, cause);
		}

	}

	static final int KEPT = 14;

	private static final Logger log = LoggerFactory.getLogger(TrackerCopy.class);

	private static final String NAME = "tracker-copy-";

	/** Only files with such a name are ever deleted. */
	private static final Pattern OWN_FILE = Pattern.compile(NAME + "\\d{4}-\\d{2}-\\d{2}\\.xlsx");

	private static final List<Column<Application>> APPLICATION_COLUMNS = List.of(
			new Column<>("Applied on", 12, false, Application::appliedOn),
			new Column<>("Company", 30, false, Application::company),
			new Column<>("Title", 45, false, Application::title),
			new Column<>("Website", 12, false, Application::portal),
			new Column<>("Applied", 12, false, application -> JobFileWriter.applied(application.status())),
			new Column<>("By", 14, false, application -> by(application.appliedBy())),
			new Column<>("Link", 40, false, Application::url));

	private final Path tracker;

	private final Path folder;

	private final JobPostings postings;

	private final ApplicationClaims claims;

	private final JobFileWriter writer;

	private final Clock clock;

	/** For the file, not for data: two portals can finish at the same moment. */
	private final ReentrantLock lock = new ReentrantLock();

	TrackerCopy(PathSettings paths, JobPostings postings, ApplicationClaims claims, JobFileWriter writer, Clock clock) {
		this.tracker = paths.trackerFile();
		this.folder = paths.outputFolder().resolve("tracker-copies");
		this.postings = postings;
		this.claims = claims;
		this.writer = writer;
		this.clock = clock;
	}

	/** At the end of a run, whose result does not depend on it: this never fails. */
	void writeAfterRun(RunEvents events) {
		try {
			write();
			events.say("I wrote a fresh copy of your tracker with all jobs in it.");
		}
		catch (NotWrittenException ex) {
			log.warn("The tracker copy was not written", ex);
			events.say("I could not write the copy of your tracker. " + ex.getMessage());
		}
	}

	/** Returns the file, which replaces an earlier one of the same day. */
	Path write() throws NotWrittenException {
		lock.lock();
		try {
			if (tracker.startsWith(folder)) {
				throw new NotWrittenException("Your tracker is in the folder of the copies. Please move it.", null);
			}
			byte[] original = readTracker();
			Path file = folder.resolve(NAME + BusinessTime.dateOf(clock.instant()) + ".xlsx");
			Path unfinished = folder.resolve("unfinished.tmp");
			Files.createDirectories(folder);
			// From memory, so that POI has no file it could save into.
			try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(original));
					OutputStream out = Files.newOutputStream(unfinished)) {
				writer.addSheet(workbook, freeName(workbook, "Jobs"), JobFileWriter.JOB_COLUMNS, postings.findAllForExport());
				writer.addSheet(workbook, freeName(workbook, "Applications"), APPLICATION_COLUMNS, claims.findAll());
				workbook.write(out);
			}
			replace(unfinished, file);
			deleteOld();
			return file;
		}
		// POI reports a damaged file through several unrelated runtime exceptions.
		catch (IOException | RuntimeException ex) {
			throw new NotWrittenException("Something went wrong. The log file of the app has the details.", ex);
		}
		finally {
			lock.unlock();
		}
	}

	private byte[] readTracker() throws NotWrittenException {
		try {
			return Files.readAllBytes(tracker);
		}
		catch (NoSuchFileException ex) {
			throw new NotWrittenException("I cannot find your tracker. Its place is in the settings file.", ex);
		}
		catch (IOException ex) {
			throw new NotWrittenException("I cannot read your tracker. If it is open in another program, close it there.", ex);
		}
	}

	/** In one step, so that a crash leaves the old copy or the new one, but never half of one. */
	private static void replace(Path unfinished, Path file) throws NotWrittenException {
		try {
			Files.move(unfinished, file, StandardCopyOption.ATOMIC_MOVE);
		}
		catch (IOException ex) {
			throw new NotWrittenException("Today's copy is probably open in Excel. Close it and try again.", ex);
		}
	}

	private void deleteOld() throws IOException {
		List<Path> old;
		try (Stream<Path> files = Files.list(folder)) {
			// The date in the name sorts them, not the time of the file, which copying can change.
			old = files.filter(file -> OWN_FILE.matcher(file.getFileName().toString()).matches())
				.sorted(Comparator.comparing((Path file) -> file.getFileName().toString()).reversed())
				.skip(KEPT)
				.toList();
		}
		for (Path file : old) {
			try {
				Files.delete(file);
			}
			catch (IOException ex) {
				// Open in Excel; the next copy tries again.
				log.warn("An old tracker copy was not deleted: {}", file.getFileName());
			}
		}
	}

	private static String freeName(Workbook workbook, String name) {
		return (workbook.getSheet(name) == null) ? name : name + " (app)";
	}

	private static String by(AppliedBy by) {
		return switch (by) {
			case AGENT -> "The app";
			case USER -> "Me";
			case IMPORT -> "Before the app";
		};
	}

}
