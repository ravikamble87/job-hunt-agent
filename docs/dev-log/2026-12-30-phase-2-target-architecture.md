# Dev log: Phase 2 — target architecture

**Date:** 2026-12-30
**Outcome:** the plan for the sweep, the people search and the guardrails is written down in [architecture.md](../architecture.md), each part marked as built or planned. No code changed.

## Decisions

- [ADR 0009](../adr/0009-approve-then-act.md): the agent may apply after approval, within caps. It replaces the propose-only rule (0004) and the read-only rule for LinkedIn (0005).
- [ADR 0010](../adr/0010-postgresql-is-the-record.md): PostgreSQL is the record, Excel a one-way copy.
- [ADR 0011](../adr/0011-contact-data-and-email.md): which contacts are looked up and stored, and that the user sends every email.

The old records stay as they were, apart from their status: they explain why the project started more strictly.

## Next

The morning sweep, with Naukri from start to finish in `APPROVE_FIRST` mode.
