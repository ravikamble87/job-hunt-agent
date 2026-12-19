# Dev log: Phase 1, Task 5 — read endpoints

**Date:** 2026-12-19
**Outcome:** companies, their signals, today's run and its steps can be read as JSON; `./mvnw -B verify` passes (138 tests).

## What was set up

- `GET /api/companies`: filters `bucket`, `segment` and `status`; paging with `page` (from 0) and `size` (1-100, default 20). Best signal score first.
- `GET /api/companies/{id}`: all fields and the signals.
- `GET /api/runs/today`: today's run, with the reason if it failed.
- `GET /api/runs/{id}/steps`: the steps started so far.
- `scripts/run-daily.ps1` now prints the links to the run and its steps.
- `BusinessTime`: the one place that knows a business day is a day in India. The run lock uses it too.

Unknown ids, and a day without a run, return 404. Invalid parameters return 400.

## Issues

None.

## Decisions

- **Queries are separate from the code that writes** (`CompanyQueries`, `RunQueries`), and return view records. The JSON can stay the same when tables change.
- **`segment` matches any part of the text**, in any case, because segments are free text and almost all different. It uses `position()`, not `LIKE`, so `%` in the filter is an ordinary character.
- **The order ends with the id**, so a company cannot appear on two pages or on none.
- **A page size over 100 is an error**, not silently reduced.
- **Times are returned in UTC.** The dashboard converts them for display.

## Known limitation

Paging uses `OFFSET`, which gets slower on high pages. That does not matter for a few hundred companies.

## Next

Task 6: security. It needs a Google OAuth client first.
