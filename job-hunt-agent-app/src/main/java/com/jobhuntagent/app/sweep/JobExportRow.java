package com.jobhuntagent.app.sweep;

import java.time.LocalDate;
import java.util.List;

import com.jobhuntagent.domain.ClaimStatus;
import com.jobhuntagent.domain.JobDecision;

/** A job as it is written into a file. The dates are days in India; the claim is null if nobody applied. */
record JobExportRow(Integer score, String title, String company, String location, String experience, String portal,
		String url, LocalDate firstSeen, Boolean applyHere, ClaimStatus claimStatus, String claimedOn,
		LocalDate appliedOn, JobDecision decision, List<String> reasons, String manualReason) {
}
