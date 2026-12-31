package com.jobhuntagent.app.tracker;

import java.nio.file.Path;

/** Writes everything the app knows into a file of its own, in the form of the user's tracker. */
public interface Exporter {

	/**
	 * Returns the file, one per day in India. A second export on the same day replaces it; files
	 * of other days are never touched, and the tracker itself is only read.
	 */
	Path export() throws NotExportedException;

	/** The message is a sentence for the user. */
	class NotExportedException extends Exception {

		public NotExportedException(String message, Throwable cause) {
			super(message, cause);
		}

	}

}
