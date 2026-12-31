package com.jobhuntagent.app.llm;

import com.jobhuntagent.app.run.RunEvents;
import com.jobhuntagent.domain.AgentType;

/**
 * Who asks a model, and about what. {@code subject} connects the question, the answer and the
 * verdict with the thing they are about, such as "company:12".
 */
public record Caller(AgentType agent, String subject, RunEvents events) {
}
