package com.jobhuntagent.domain;

/** What a model is asked to do. The model is chosen per task, and so are its results compared. */
public enum LlmTask {
	SCORE, EXTRACT, RESEARCH, DRAFT, VERIFY
}
