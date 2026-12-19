# Dev log: Phase 1 — summary

**Date:** 2026-12-19
**Outcome:** the base for Phase 2 is in place: companies and profile as data, a run that executes, fails and resumes cleanly, one command to start it, read endpoints and a login. 199 tests.

## What was built

1. [Tracker import](2026-12-19-phase-1-tracker-import.md)
2. [Candidate profile and keyword bank](2026-12-19-phase-1-candidate-profile.md)
3. [Run lifecycle](2026-12-19-phase-1-run-lifecycle.md)
4. [Run command](2026-12-19-phase-1-run-command.md)
5. [Read endpoints](2026-12-19-phase-1-read-endpoints.md)
6. [Security](2026-12-19-phase-1-security.md)
7. ADRs [0002](../adr/0002-spring-ai-over-langchain4j.md) to [0006](../adr/0006-utc-jvm-business-dates-in-india.md)

## "Phase 1 done" checklist

- [x] **One command creates today's run.** This replaces "a morning logon creates a run": automatic starts were postponed, and the API and script are ready for them.
- [x] **A `FAILED` day can be resumed with a `MANUAL` trigger**, proven by the contract tests.
- [x] **Unauthenticated calls return 401 and health stays public.**
- [x] **CI is green; README and dev logs are up to date.**
- [ ] **`GET /api/companies?bucket=TARGET_IMMEDIATELY` returns the real companies after the import.** Checked with the real tracker and a throwaway database; the import into the real database is still to be done.
- [ ] **The profile and keyword bank load from the private folder.** The loader works and only samples are in this repository, but the private files still have to be written.

Also open: one complete Google sign-in by the account owner. Automated checks end at Google's sign-in page.

## Where Phase 2 starts

- Implement `Step` for one `DailyStep` and remove its placeholder from `PlaceholderStepsConfig`.
- Build the LLM gateway first: it writes `llm_cost_ledger` and enforces `budget`, and every step uses it.
- Decide whether repeating a `PARTIAL` step should also repeat the later steps that used its output.
- Replace `static/index.html` with the dashboard.
