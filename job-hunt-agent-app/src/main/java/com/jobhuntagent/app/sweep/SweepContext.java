package com.jobhuntagent.app.sweep;

import com.jobhuntagent.app.run.RunEvents;

/** The run a piece of work belongs to, and where to tell the user about it. */
record SweepContext(long runId, RunEvents events) {
}
