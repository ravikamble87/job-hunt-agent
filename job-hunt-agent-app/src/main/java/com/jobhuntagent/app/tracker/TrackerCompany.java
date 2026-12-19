package com.jobhuntagent.app.tracker;

import java.math.BigDecimal;
import java.util.List;

import com.jobhuntagent.domain.CompanyBucket;
import com.jobhuntagent.domain.RemoteModel;

/** One company as read from the tracker, merged from both sheets. Null means "not stated". */
record TrackerCompany(String name, String segment, RemoteModel remoteModel, CompanyBucket bucket, Boolean hiddenGem,
		BigDecimal signalScore, BigDecimal hiringProbability, String hiringTimeline, String notes,
		List<TrackerSignal> signals) {
}
