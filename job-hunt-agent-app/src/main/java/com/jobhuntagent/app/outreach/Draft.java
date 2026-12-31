package com.jobhuntagent.app.outreach;

/** {@code subject} is only for e-mails. {@code warning} says what the check did not like, or is null. */
public record Draft(String subject, String text, String warning) {
}
