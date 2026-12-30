package com.jobhuntagent.app.sweep;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import com.jobhuntagent.app.config.BusinessTime;
import com.jobhuntagent.app.settings.PathSettings;
import com.jobhuntagent.domain.AppliedBy;

import org.springframework.stereotype.Component;

/**
 * Applications that were made without this app: other tasks of the user write them into
 * {@code <portal>/shortlisted-jobs.csv}. The files are only read.
 */
@Component
class AppliedElsewhere {

	private static final String FILE = "shortlisted-jobs.csv";

	private final Path folder;

	private final ApplicationClaims claims;

	private final JobPostings postings;

	private final Clock clock;

	AppliedElsewhere(PathSettings paths, ApplicationClaims claims, JobPostings postings, Clock clock) {
		this.folder = paths.appliedListsFolder();
		this.claims = claims;
		this.postings = postings;
		this.clock = clock;
	}

	/**
	 * Claims these jobs, so that nobody applies to them again. Returns how many were not known yet.
	 * @throws IllegalStateException if a list cannot be read; then nobody knows, and nothing may be applied to
	 */
	int remember() {
		if (folder == null) {
			return 0;
		}
		try (Stream<Path> portals = Files.list(folder)) {
			int added = 0;
			for (Path portal : portals.filter(path -> Files.isRegularFile(path.resolve(FILE))).toList()) {
				added += remember(portal);
			}
			return added;
		}
		catch (IOException | UncheckedIOException ex) {
			throw new IllegalStateException("The lists of earlier applications cannot be read", ex);
		}
	}

	private int remember(Path portal) throws IOException {
		List<List<String>> rows = parse(Files.readString(portal.resolve(FILE)).replaceFirst("^\uFEFF", ""));
		if (rows.isEmpty()) {
			return 0;
		}
		List<String> header = rows.getFirst();
		int date = column(header, "date");
		int title = column(header, "title");
		int company = column(header, "company");
		int location = column(header, "location");
		int url = column(header, "url");
		int status = column(header, "status");
		String name = portal.getFileName().toString().toLowerCase(Locale.ROOT);
		int added = 0;
		for (List<String> row : rows.subList(1, rows.size())) {
			if (row.size() != header.size()) {
				throw new IllegalStateException("A row of " + name + "/" + FILE + " has the wrong number of columns");
			}
			if (row.get(status).strip().toLowerCase(Locale.ROOT).startsWith("applied")) {
				LocalDate day = day(row.get(date));
				JobFingerprint job = JobFingerprint.of(row.get(company), row.get(title), row.get(location));
				boolean isNew = claims.recordApplied(null, name, job, day, AppliedBy.IMPORT);
				// The other tool may have written the same job down differently, such as its cities in another order.
				for (JobPostings.Match posting : postings.findByLink(row.get(url))) {
					isNew |= claims.recordApplied(posting.id(), name, posting.fingerprint(), day, AppliedBy.IMPORT);
				}
				added += isNew ? 1 : 0;
			}
		}
		return added;
	}

	private static int column(List<String> header, String name) {
		int index = header.indexOf(name);
		if (index < 0) {
			throw new IllegalStateException("A " + FILE + " has no column " + name);
		}
		return index;
	}

	private LocalDate day(String text) {
		try {
			return LocalDate.parse(text.strip().substring(0, Math.min(10, text.strip().length())));
		}
		catch (DateTimeParseException ex) {
			// The day is only shown; that somebody applied is what counts.
			return BusinessTime.dateOf(clock.instant());
		}
	}

	/** Fields in quotes may hold commas, line breaks and doubled quotes. */
	private static List<List<String>> parse(String csv) {
		List<List<String>> rows = new ArrayList<>();
		List<String> row = new ArrayList<>();
		StringBuilder field = new StringBuilder();
		boolean quoted = false;
		for (int i = 0; i < csv.length(); i++) {
			char c = csv.charAt(i);
			if (quoted) {
				if (c != '"') {
					field.append(c);
				}
				else if (i + 1 < csv.length() && csv.charAt(i + 1) == '"') {
					field.append(c);
					i++;
				}
				else {
					quoted = false;
				}
			}
			else if (c == '"') {
				quoted = true;
			}
			else if (c == ',') {
				row.add(field.toString());
				field.setLength(0);
			}
			else if (c == '\n') {
				endRow(rows, row, field);
				row = new ArrayList<>();
			}
			else if (c != '\r') {
				field.append(c);
			}
		}
		if (quoted) {
			throw new IllegalStateException("A " + FILE + " ends inside quotes");
		}
		endRow(rows, row, field);
		return rows;
	}

	private static void endRow(List<List<String>> rows, List<String> row, StringBuilder field) {
		row.add(field.toString());
		field.setLength(0);
		if (row.size() > 1 || !row.getFirst().isBlank()) {
			rows.add(row);
		}
	}

}
