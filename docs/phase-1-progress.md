# Phase 1 progress

All tasks are done. The open issues below need the user.

## Done

- Task 1, tracker import: [dev log](dev-log/2026-12-19-phase-1-tracker-import.md)
- Task 2, candidate profile: [dev log](dev-log/2026-12-19-phase-1-candidate-profile.md)
- Task 3, run lifecycle: [dev log](dev-log/2026-12-19-phase-1-run-lifecycle.md)
- Task 4, one command to start a run: [dev log](dev-log/2026-12-19-phase-1-run-command.md)
- Task 5, read endpoints: [dev log](dev-log/2026-12-19-phase-1-read-endpoints.md)
- Task 6, security: [dev log](dev-log/2026-12-19-phase-1-security.md)
- Task 7, docs and close-out: [summary and checklist](dev-log/2026-12-19-phase-1-summary.md)

## Next

Phase 2 (GenAI). Where to start is in the [summary](dev-log/2026-12-19-phase-1-summary.md).

## Agreed decisions

- **Manual runs only for now**, started with one command (`scripts/run-daily.ps1`). `LOGON` and `SCHEDULE` stay in the API and tests; registering Windows tasks comes later.
- **A failed step stops the run**, which becomes `FAILED` with the step and reason stored.
- **A run may take 30 minutes**; after that it is stopped and marked `FAILED`. A resume gets a fresh 30 minutes.
- **`PARTIAL`** means the run finished, but a step reported a gap such as an unreachable source.
- **After a crash**, a run still marked `RUNNING` can be resumed once its 30 minutes are up.
- **Steps:** 1 Connections, 2 Status check, 3 Active processes, 4 Accelerators 1 and 9, 5 Deep research, 6 Contacts, 7 Dedupe, 8 Next steps. `ACTIVE_ONLY` runs 1-3 and 7-8.
- **The app gets a Compose service** with the tracker and config folders mounted read-only.
- **The trigger token works only on the trigger endpoint**, not for reading the run status.
- **The repository is public:** no real company names, tracker text or profile facts in code, tests or docs.

## Open issues

- Some companies are named differently in the two tracker sheets and are imported twice. The import report lists them; fix the names in Excel before the first real import.
- The private config folder is still empty. The real `profile-facts.yaml` and `keyword-bank.yaml` have to be written (format: `config-samples/README.md`); until then, set `PROFILE_CONFIG_DIR` to `config-samples`.
- The complete Google sign-in has to be tried once by the owner of the account. Automated checks go only as far as Google's sign-in page.
