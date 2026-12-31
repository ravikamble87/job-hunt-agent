# ADR 0012: Five independent phases instead of eight steps

**Status:** Accepted
**Date:** 2026-12-31

## Context

The first design had eight steps in a row, and the first failure ended the run. Most of the work happens on websites, where failures are normal: a captcha at one portal must not cost the results of the others.

## Decision

- A run has five phases. None needs the result of another. Phase 4 is the work of the user in the dashboard, so the run does not execute it.
- Each phase has its own time limit, and the whole run has one too. The last minutes are kept free for tidying up and the export.
- The job portals run beside LinkedIn. The two LinkedIn phases run one after the other, because LinkedIn must only ever see one slow visitor.
- A phase saves what it finds as soon as it finds it. Stopping it loses nothing.
- "One agent per place" is a unique index in the database, not a lock in Java.

## Alternatives considered

- **Steps with retries:** still one queue, in which a slow website delays everything.
- **A workflow engine:** more than one laptop and one user need.

## Consequences

- A run can end "partly done". A click goes on with the phases that did not finish.
- A phase cannot count on fresh data from another one, only on what is in the database.
