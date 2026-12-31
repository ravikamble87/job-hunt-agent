# ADR 0010: PostgreSQL is the record, Excel is a copy

**Status:** Accepted
**Date:** 2026-12-30 (the first step was built on 2026-12-31)

## Context

- The user has kept everything in one Excel tracker: companies, contacts, messages and next steps.
- The app needs unique constraints, counters and parallel writes. A workbook has none of these, and is locked while it is open.
- Excel is still the best format for reading, sharing and keeping a backup.

## Decision

- Every job, application and follow-up is stored in PostgreSQL first.
- An **export** gives the filtered list as Excel, CSV or JSON. A "safe to share" option leaves out contacts, messages and notes.
- A **tracker copy** is written after each run on a portal, with the tabs of the user's tracker and new ones for jobs. There is one per day, and the last 14 are kept.
- **Both go one way.** Changes in an exported file are not read back.
- **The user's own tracker is never written to.**

The move happens in two steps. First only jobs are in the database, and the other tabs are carried over as they are. Then those tabs are imported too, and from that day the old tracker is no longer edited.

## Alternatives considered

- **Excel as the record:** no protection against two agents writing at once, or against double applications.
- **Synchronising both ways:** two masters, and a conflict whenever a cell and a row were both changed.
- **No Excel at all:** the user could not send the list to someone for review.

## Consequences

- Between the two steps, companies and contacts still have their master in the old tracker.
- Other tools that write to the old tracker have to be moved or stopped at the second step.
- Text from portals can look like a formula, so exports write it as plain text.

## When to revisit

If editing in Excel turns out to be needed. The answer would be an explicit import with a dry run, as for the tracker today.
