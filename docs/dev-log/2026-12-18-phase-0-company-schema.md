# Dev log: Phase 0 — target company schema

**Date:** 2026-12-18
**Outcome:** V2 migration adds `company` and `company_signal`, shaped by the outputs of the targeting, deep research and remote search prompts (Accelerators 1, 2 and 9); `./mvnw -B verify` passes (28 tests).

## What was set up

- `V2__company_and_signals.sql`: `company` holds the latest scores and priority bucket; `company_signal` holds one row per observed S.M.A.R.T signal.
- Domain enums: `RemoteModel`, `CompanyBucket`, `CompanyStatus`, `CompanySource`, `SmartCategory`.
- `CompanySchemaTest` on pgvector Postgres, using made-up companies only.

## Decisions

- **Names are unique on `lower(name)`**, so "Acme" and "ACME" are one company. An expression cannot be a `UNIQUE` constraint, so this is a unique index.
- **Signals are unique per company, category and `md5(description)`**, so a re-import adds no duplicates. The hash is there because long text can exceed the btree entry limit.
- **`observed_on` may be empty:** the existing spreadsheet has no signal date column, and an invented date would be worse than none.
- **`hiring_timeline` is free text and `ats_type` has no `CHECK`**, because neither has a fixed set of values yet.
- **A test compares each `CHECK` list with its Java enum, both ways**, as the values live in two places.

## Known limitations

- A new run overwrites a company's scores; no score history is kept.
- `action_item.action_id` (V1) is unique but uses `MMDD-n`, so an ID can clash with one from the previous year. To be fixed in its own migration.

## Next

Import from the job-search tracker and an endpoint to list companies. Later migrations: contacts, role openings, company research, outreach and process stage.
