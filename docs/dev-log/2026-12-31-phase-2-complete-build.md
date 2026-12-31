# Dev log: the complete build

**Date:** 2026-12-31
**Outcome:** see the milestones below. Assumptions are in [decisions.md](../decisions.md), the state before it in the [audit](2026-12-31-audit.md).

## M0: settings and private folder

- Three files in `private/config` instead of one; every key has a default. A test starts the app with the example and with only the required keys, and both must give the same settings. So the example can never show a default that is not true.
- Lists of records cannot have a `@DefaultValue`, so the scoring criteria get theirs in the constructor of the record.

## M1: database

- New tables for contacts, posts, actions and verdicts (`V12`), with the rules the user relies on as constraints: one contact per job, nothing deleted, no model that checks itself.
- `action_item` and `ProcessStage` were never used and are gone.
