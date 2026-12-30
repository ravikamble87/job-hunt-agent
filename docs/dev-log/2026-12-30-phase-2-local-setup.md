# Dev log: Phase 2 — local setup without Docker

**Date:** 2026-12-30
**Outcome:** one settings file configures the app, and a script prepares the PostgreSQL that is already on the laptop. `./mvnw -B verify` passes (235 tests). The script's functions are tested against a throwaway container; the first run on the real server is still to come.

## What was set up

- **`private/settings.yaml`** replaces the separate environment variables. `config-samples/settings.example.yaml` explains every setting. It is read into typed records and checked at startup, and all problems are listed together. Environment variables still override it.
- **`scripts/setup-postgres.ps1`** creates the user `jobhunt` and the databases `jobhuntagent` and `jobhuntagent_test`, and writes the connection into the settings file. It can be run again safely.
- **PostgreSQL 15 without pgvector**, in tests and Compose too: [ADR 0007](../adr/0007-postgresql-15-without-pgvector.md).
- Redis and Grafana are gone from Compose, because nothing used them. Compose is now optional, with PostgreSQL on port 5433.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | The pre-commit hook blocked a test | A made-up token in the test looked like a real one | The value starts with `test-`, which the hook knows as harmless; the hook stays strict |

## Decisions

- **Passwords go to `psql` through stdin and the environment**, never as arguments, which other programs can read.
- **Statement logging is off while the password is set**, so it does not reach the server log even if the command fails.
- **A repeated run keeps a password that still works** and asks for a new one only if it does not.
- **A database with another owner stops the script.** It is never taken over or changed.
- **The settings file is edited line by line**, not rewritten from parsed YAML, so comments and all other values stay.

## Known limitations

- `run-daily.ps1` still starts the app through Compose and does not work with the new settings yet. It is next.
- Installing PostgreSQL with winget, for a machine that has none, is not tested.
