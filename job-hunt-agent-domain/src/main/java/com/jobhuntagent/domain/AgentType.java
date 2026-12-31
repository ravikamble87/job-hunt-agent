package com.jobhuntagent.domain;

/** Who does a piece of work. Each has an interface of its own; only the LinkedIn ones may visit LinkedIn. */
public enum AgentType {
	PORTAL_REFRESH, PORTAL_SEARCH, JOB_SCORER, LINKEDIN_POST_SCOUT, LINKEDIN_JOB_SEARCH, LINKEDIN_CONTACT_FINDER,
	COMPANY_RESEARCH, INVITE_DRAFTER, MESSAGE_DRAFTER, EMAIL_DRAFTER, OUTREACH_SENDER, OUTPUT_VERIFIER, EXPORTER
}
