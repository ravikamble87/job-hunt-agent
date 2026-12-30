package com.jobhuntagent.app.config;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** The JVM runs in UTC, but a business day is a calendar day in India. */
public final class BusinessTime {

	private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

	private BusinessTime() {
	}

	public static LocalDate dateOf(Instant instant) {
		return LocalDate.ofInstant(instant, ZONE);
	}

	/** The moment the business day of {@code instant} began. */
	public static Instant startOfDay(Instant instant) {
		return dateOf(instant).atStartOfDay(ZONE).toInstant();
	}

}
