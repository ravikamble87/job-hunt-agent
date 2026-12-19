package com.jobhuntagent.app.company;

import java.math.BigDecimal;

import com.jobhuntagent.domain.CompanyBucket;
import com.jobhuntagent.domain.CompanyStatus;
import com.jobhuntagent.domain.RemoteModel;

/** A company in the list. Scores, bucket and remote model are null when not known. */
record CompanyView(long id, String name, String segment, String city, RemoteModel remoteModel, CompanyBucket bucket,
		boolean hiddenGem, BigDecimal signalScore, BigDecimal opportunityScore, BigDecimal hiringProbability,
		String hiringTimeline, CompanyStatus status) {
}
