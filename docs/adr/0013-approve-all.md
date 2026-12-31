# ADR 0013: "Approve all" is allowed, for what is on the screen

**Status:** Accepted; replaces "no bulk sending" in [ADR 0009](0009-approve-then-act.md)
**Date:** 2026-12-31

## Context

ADR 0009 asked for a separate approval of each message. With several drafts a day, the user wants to read the list, reject what does not fit and approve the rest with one click.

## Decision

- "Approve all" approves the rows that the page shows. The page sends their ids, so a draft that was added a moment ago is not approved unseen.
- Rejected rows stay rejected. An edited draft is saved before it is approved.
- Daily limits and office hours hold after an approval as well.
- There is still no mode that sends messages without an approval.

## Alternatives considered

- **Approve everything in the database that waits:** simpler, but it could send a text that nobody has seen.

## Consequences

- The user can approve a text without reading it. Drafts that failed a check say "please check" in their row.
