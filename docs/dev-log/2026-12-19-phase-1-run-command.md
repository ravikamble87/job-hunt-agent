# Dev log: Phase 1, Task 4 — one command to run it

**Date:** 2026-12-19
**Outcome:** `.\scripts\run-daily.ps1` starts the app if needed and triggers today's run; checked in Windows PowerShell 5.1 against a separate Compose project. `./mvnw -B verify` still passes (117 tests).

## What was set up

- `scripts/run-daily.ps1`: checks the settings, builds and starts the `app` container, waits for `/actuator/health`, triggers a `MANUAL` run and logs to `%LOCALAPPDATA%\job-hunt-agent\run-daily.log`. Running it again resumes a failed run.
- An `app` service in `deploy/docker-compose.yaml`, on 127.0.0.1 only, with the tracker and profile folders mounted read-only.
- New settings in `deploy/.env.example`: `APP_HOST_PORT`, `TRACKER_DIR`, `TRACKER_FILE`, `PROFILE_CONFIG_DIR`.

## Changed from the original plan

The plan was two Windows scheduled tasks (at logon and 08:45). For now, runs are started by hand only. `LOGON` and `SCHEDULE` stay in the API and the contract tests, and the script has a `-TriggerType` option, so Task Scheduler can call the same script later.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | When the app failed to start, the script showed 25 lines of log around the actual reason | Spring Boot prints its explanation last, after the normal log | Show only the part after `APPLICATION FAILED TO START` |

## Decisions

- **The app runs in Compose, not as a host process.** All settings are in one gitignored file, `deploy/.env`, and the app and database start together.
- **The `app` service has a Compose profile**, so a plain `docker compose up -d` still starts only the infrastructure and needs no new settings.
- **The image is built on every call.** Without changes this takes seconds; a stale container that silently runs old code would be worse.
- **The folder with the tracker is mounted, not the file.** Excel replaces the file when saving, and a mounted file would stay at the old version. The price is that the container can read the whole folder.
- **The script is plain ASCII**, because Windows PowerShell 5.1 misreads UTF-8 files without a byte-order mark.

## Known limitations

- Docker Desktop must already be running.
- The script reports that the run was started, not how it ended.
- From inside the container, a lock held by Excel may not be visible; the import then reads the last saved version.

## Next

Task 5: read endpoints.
