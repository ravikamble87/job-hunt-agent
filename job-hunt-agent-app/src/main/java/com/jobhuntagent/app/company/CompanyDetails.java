package com.jobhuntagent.app.company;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.jobhuntagent.domain.CompanySource;
import com.jobhuntagent.domain.SmartCategory;

/** One company with everything stored about it. In JSON, the list fields are at the top level. */
record CompanyDetails(@JsonUnwrapped CompanyView company, String careersUrl, String atsType, CompanySource source,
		String notes, Instant createdAt, List<SignalView> signals) {

	/** {@code observedOn} is null when the source gave no date. */
	record SignalView(SmartCategory category, String description, String sourceUrl, LocalDate observedOn) {
	}

}
