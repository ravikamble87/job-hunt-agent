package com.jobhuntagent.app.run;

import java.time.Instant;

import com.jobhuntagent.domain.RunEventKind;
import tools.jackson.databind.JsonNode;

/** An entry of the journal as shown to the user. {@code stepNo} is null for the run itself. */
record RunEventView(int seq, Integer stepNo, Instant at, RunEventKind kind, String message, JsonNode detail) {
}
