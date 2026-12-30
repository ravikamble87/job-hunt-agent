package com.jobhuntagent.domain;

/** What an entry in the journal of a run is about. */
public enum RunEventKind {
    RUN_STARTED, STEP_STARTED, SAY, PROMPT, MODEL_REPLY, TOOL_CALL, CHECK, STEP_FINISHED, RUN_FINISHED, PROBLEM;
}
