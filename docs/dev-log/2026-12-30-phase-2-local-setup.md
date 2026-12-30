# Dev log: Phase 2 — local setup without Docker

**Date:** 2026-12-30
**Outcome:** one settings file configures the app, and a script prepares the PostgreSQL that is already on the laptop. `./mvnw -B verify` passes (239 tests). The app starts on the native server and Flyway applies V1 to V4; a second start changes nothing.

## What was set up

- **`private/settings.yaml`** replaces the separate environment variables. `config-samples/settings.example.yaml` explains every setting. It is read into typed records and checked at startup, and all problems are listed together. Environment variables still override it.
- **The settings for the coming steps**: apply mode and limits (one automatic and one manual job per portal), portals with their queries and pauses, LinkedIn limits, and a model per kind of task.
- **`scripts/setup-postgres.ps1`** creates the user `jobhunt` and the databases `jobhuntagent` and `jobhuntagent_test`, and writes the connection into the settings file. It can be run again safely.
- **PostgreSQL 15 without pgvector**, in tests and Compose too: [ADR 0007](../adr/0007-postgresql-15-without-pgvector.md).
- **`scripts/run-daily.ps1`** checks PostgreSQL, builds and starts the jar in the background, triggers the run and opens the viewer. `-Stop` ends the app.
- **Local tests** run on `jobhuntagent_test`. GitHub still uses a container.
- Redis and Grafana are gone from Compose, because nothing used them. Compose is now optional, with PostgreSQL on port 5433.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | The pre-commit hook blocked a test | A made-up token in the test looked like a real one | The value starts with `test-`, which the hook knows as harmless; the hook stays strict |
| 2 | Contexts failed with `NumberFormatException: "10s"` | Hikari takes its timeouts as plain milliseconds, unlike the durations of Spring Boot | `idle-timeout: 10000` |

## Decisions

- **Passwords go to `psql` through stdin and the environment**, never as arguments, which other programs can read.
- **Statement logging is off while the password is set**, so it does not reach the server log even if the command fails.
- **A repeated run keeps a password that still works** and asks for a new one only if it does not.
- **A database with another owner stops the script.** It is never taken over or changed.
- **Portal names are text, not an enum**, so a new portal is a new entry in the file. LinkedIn is off in the example and allows only Easy Apply.
- **The daily cap of a portal always wins** over its own or the general number of automatic applications.
- **One schema per test context.** Several contexts are open at once and each expects an empty database. The schema is dropped at the end; one left by a killed run is removed after a day.
- **Few idle connections in tests**, because all contexts now share one server with 100 connections.
- **The app is stopped by process id and command line together**, because Windows reuses ids.
- **The settings file is edited line by line**, not rewritten from parsed YAML, so comments and all other values stay.

## Known limitations

- `run-daily.ps1` uses an app that is already running, so changed code or settings need `-Stop` first.
- Installing PostgreSQL with winget, for a machine that has none, is not tested.
