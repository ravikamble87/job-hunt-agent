# Dev log: Phase 0, Task 2 — once-a-day run lock

**Date:** 2026-12-18
**Outcome:** `POST /api/runs/trigger` starts at most one run per Indian calendar day, also under concurrent calls; `./mvnw -B verify` passes (9 tests).

## What was set up

- Domain: `TriggerType` enum and `RunTriggerResult` record.
- `RunTrigger` interface with `JdbcRunTrigger` (`JdbcClient`, injected `Clock`), and a `ClockConfig` bean (`Clock.systemUTC()`).
- `RunController`: 201 when the call started the run, 200 when today's run already exists, 400 for unknown enum values.
- `RunTriggerContractTest` (abstract, any implementation can run it), `JdbcRunTriggerContractTest` (pgvector Postgres through Testcontainers) and `RunControllerTest` (web slice).
- `TestcontainersConfiguration` made public, because the new tests are in a subpackage.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | All database tests failed: `Could not find a valid Docker environment` | Docker Desktop was not running | Started it; no code change |

## Decisions

- **The lock is the `UNIQUE (run_date)` constraint**, used through `INSERT ... ON CONFLICT DO NOTHING RETURNING id`. It also holds across several app instances, which Java synchronization would not.
- **No `@Transactional` on the trigger:** the insert commits on its own, and the loser's `SELECT` runs on a fresh snapshot that includes the winner's row.
- **The clock is read once per call**, so `run_date` and `started_at` cannot fall on different sides of midnight.
- **`SKIPPED_ALREADY_RAN` is only returned, not stored:** the winner's row keeps its own status.

## Known limitation

The lock means "one run was started", not "one run succeeded". A run that fails, or is left `RUNNING` by a crash, blocks the rest of that day. Retry needs its own rules and is a separate task.
