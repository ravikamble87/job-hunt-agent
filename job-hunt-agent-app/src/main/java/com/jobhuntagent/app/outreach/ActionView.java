package com.jobhuntagent.app.outreach;

import java.time.Instant;
import java.util.List;

import com.jobhuntagent.domain.ActionStatus;
import com.jobhuntagent.domain.ActionType;
import com.jobhuntagent.domain.ReplyKind;

/** An action on the page. {@code waitingFor} says why something approved was not sent yet. */
record ActionView(long id, ActionType type, ActionStatus status, String subject, String text, String warning, String result,
		String waitingFor, Person contact, List<Job> jobs, Instant createdAt, Instant sentAt, ReplyKind reply,
		String replySummary) {

	record Person(long id, String name, String role, String company, String linkedinUrl, String email, boolean doNotContact) {
	}

	record Job(long id, String title, String company, String url, String portal, Integer score) {
	}

	record HistoryEntry(ActionStatus status, String note, Instant at) {
	}

}
