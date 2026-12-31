# Dev log: the complete build

**Date:** 2026-12-31
**Outcome:** see the milestones below. Assumptions are in [decisions.md](../decisions.md), the state before it in the [audit](2026-12-31-audit.md).

## M0: settings and private folder

- Three files in `private/config` instead of one; every key has a default. A test starts the app with the example and with only the required keys, and both must give the same settings. So the example can never show a default that is not true.
- Lists of records cannot have a `@DefaultValue`, so the scoring criteria get theirs in the constructor of the record.

## M1: database

- New tables for contacts, posts, actions and verdicts (`V12`), with the rules the user relies on as constraints: one contact per job, nothing deleted, no model that checks itself.
- `action_item` and `ProcessStage` were never used and are gone.

## M2: models

- `ModelRouter` decides which models to try, `LlmClient` asks them in that order, `OutputVerifier` checks the result, and `VerifiedWork` lets it be done again once.
- **Problem:** a contract test saw rows of other tests. **Cause:** Spring does not apply `@Transactional` of a subclass to the test methods it inherits. **Fix:** delete the rows explicitly.
- **Problem:** a test could not delete its folder right after Claude was stopped. **Cause:** the gateway ended the process but did not wait for it, and Windows keeps the folder locked until then. **Fix:** wait up to five seconds. The next real call uses the same folder, so this was not only a test problem.
