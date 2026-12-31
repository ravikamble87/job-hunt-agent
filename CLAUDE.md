# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

An AI job-search assistant (Java 21, Spring Boot 4.1, Spring AI 2) that runs as a Windows program. Once a day it refreshes profiles, finds and scores jobs, reads hiring posts, researches companies and writes drafts. **Core product rule: the user approves, then the agent acts, within caps** (ADR 0009, 0013). Applications go out only for approved jobs unless `apply.mode` is `DURING_SWEEP`; nothing goes to a person without approval.

Status: all five phases are built and tested with invented websites. Only search and applying on Naukri were seen live; the rest "needs live tuning" (`docs/portals.md`). How it fits together: `docs/architecture.md`. Assumptions: `docs/decisions.md`. State and checklist: `docs/final-report.md`.

## Commands

Run everything from the repository root; the modules depend on the parent POM and each other. Tests use the local test database if `private/config/secrets.yaml` exists (`LocalTestDatabase`, one schema per context), otherwise and on CI a container (needs Docker).

```bash
# Build and run all tests (CI runs the same without clean)
./mvnw -B clean verify

# Single test class or method; the second -D stops modules without a match from failing
./mvnw -B -pl job-hunt-agent-app -am test "-Dtest=JobHuntAgentAppApplicationTests#contextLoads" "-Dsurefire.failIfNoSpecifiedTests=false"

# Container image (the build context is the root, not the app module)
docker build -f job-hunt-agent-app/Dockerfile -t job-hunt-agent-app:dev .

# Optional: PostgreSQL in Docker instead of the native one (copy deploy/.env.example to deploy/.env first)
docker compose -f deploy/docker-compose.yaml up -d

# Build and start the app and trigger today's run, without Docker (PowerShell); -Stop ends the app
.\scripts\run-daily.ps1

# Windows program in target\windows; install-windows.ps1 also installs it
.\scripts\build-windows.ps1
```

Keep the quotes around `-D` arguments containing dots: Windows PowerShell splits them otherwise. No linter is configured.

To run the app from the IDE, either:

- Run `TestJobHuntAgentAppApplication` (test sources, working directory `job-hunt-agent-app`): a throwaway database, dummy login values and the sample profile, so Google login does not work there.
- Run `JobHuntAgentAppApplication` with the repository root as working directory. It reads `private/config`; environment variables such as `JOBHUNT_SERVER_PORT` override it.

Pass `-Duser.timezone=UTC` as a JVM option for both (see below).

## Architecture

- `job-hunt-agent-domain`: plain jar of domain enums (and later records), with no Spring dependencies.
- `job-hunt-agent-app`: the Spring Boot application; depends on domain. Persistence is Spring Data JDBC (not JPA), with the schema owned by Flyway in `src/main/resources/db/migration`.

The schema holds the rules that must survive parallel agents and a crash:

- `daily_run`: `UNIQUE (run_date)` **is** the once-a-day run lock. `run_phase` has the phases of a run.
- `agent_run`: what one agent did at one place; a partial unique index allows one running agent per place. `run_event` is its journal.
- `job_posting` (all jobs), `application_claim` (`UNIQUE (fingerprint)` **is** the guarantee against applying twice), `daily_counter` (all daily limits).
- `action`, `action_job`, `action_history`, `contact`, `linkedin_post`: archived with `archived_at`, never deleted; a trigger refuses it. In tests use `TRUNCATE ... CASCADE`.
- `llm_cost_ledger`: one row per model call, written before the call with the most it can cost. `verification`: each verdict. Both use a `subject` such as `job:naukri:123` or `contact:5`.
- `company`, `company_signal`, `paid_approval`.

Packages in the app module:

- `run`: `JdbcRunTrigger` claims or resumes the day; `DailyRunOrchestrator` runs the `PhaseWork` beans, the portals beside LinkedIn, each with a time budget. `AgentRunner` starts an agent at a place and turns every way to end into a status and a sentence. `ChangeStreams` tells open pages "changed". `LogonStart` handles `--logon`.
- `llm`: `LlmClient` is the only way to a model; `ScorecardModelRouter` chooses it (free first). One `LlmGateway` per provider (Claude CLI, Ollama, Gemini).
- `verify`: `VerifiedWork` asks a model, `OutputVerifier` checks the result with rules and another model, and it is redone once.
- `sweep`: job portals. `PortalSearch`, `PortalApply` and `PortalsPhase` do what all portals share. `NaukriAgent` and `NaukriApplier` know Naukri; the `General*` classes work from `portals.yaml`. A `PortalTab` only reads; only an `ApplyTab` clicks. Lock order: claim, portal counter, total. An error after the claim is `UNCONFIRMED` and never retried.
- `linkedin`: only these agents visit LinkedIn, at the place `linkedin`, one at a time. `LinkedInPages` has every address and selector.
- `company`: target companies and the research with AI Accelerator 0.
- `outreach`: contacts, drafts, `OutreachPlanner` (one contact per job), `ActionBoard` (the only place where something is approved), `Outbox` (the only way to an approved message), `ApprovedMessageSender`, `Archive`, `ClosePhase`.
- `mail`: Gmail, separate from the login; the token is in `private/config/gmail-token.json`.
- `tracker`: Excel import, and `TrackerExporter`, which fills a copy of the user's tracker. The original is only read.
- `dashboard`: status and banners, checks behind a row, settings in use. `desktop`: tray icon and window, only in the profile `desktop`.
- `answers`, `profile`: the user's files. `ScreeningAnswers` answers form questions without a model; `Unknown` leaves the job to the user.
- `security`: Google login for one account, and a stateless chain for the trigger token. New pages must be added to `VIEWER_PAGES`. Keep MockMvc's `csrf()` out of `SecurityHttpTest` (see its Javadoc).
- Pages: `static/*.html` share `app.js` (`live`, `row`, `checks`, text-only elements) and `app.css`. `DashboardPagesTest` opens them all in Chrome.

`FullDayTest` runs two days of the whole app with an invented outside. Extend it when phases work together in a new way.

## Conventions

- **Enum values live in two places.** Enum-like columns are `varchar` + `CHECK`, mirroring the Java enums in the domain module. Changing an enum such as `RunStatus`, `AgentType` or `ActionStatus` needs a new Flyway migration that updates the `CHECK` constraints.
- **The JVM runs in UTC everywhere.** Instants are `timestamptz`, converted to IST only for display. On Windows the JVM otherwise reports `Asia/Calcutta`, which PostgreSQL rejects (`invalid value for parameter "TimeZone"`). Surefire and the Dockerfile already set the flag; IDE and manual runs must set it themselves.
- **SQL style:** `bigint` identity keys and explicitly named constraints and indexes (`pk_`, `fk_`, `uq_`, `ck_`, `ix_`).
- **New Maven modules** must also be added to the Dockerfile, which copies each module's `pom.xml` and `src/` individually.
- **The Postgres image** (`postgres:15`, the version on the laptop) is set in both `TestcontainersConfiguration` and `deploy/docker-compose.yaml`; keep them the same.
- **Dev log:** `docs/dev-log/YYYY-MM-DD-phase-N-<topic>.md` records what was set up, issues with root cause and fix, and decisions. The README links each entry. Look here for the reasons behind existing choices.
- **Commit messages** follow Conventional Commits with a scope, e.g. `feat(db): ...`, `build(deploy): ...`.

## How to work with me
- Implement the changes I ask for, but plan first: for anything bigger than a one-line
  fix, show a file-by-file plan and wait for my OK before editing.
- After implementing, explain the key design decisions and any non-obvious lines,
  so I can defend the code in an interview.
- Keep changes small and focused: one concern per change, matching the task I gave.
- Run ./mvnw -B verify after changes; if something fails, explain the root cause
  before fixing it.
- Never commit or push without my OK.

## Rules the code does not show yet
- Business dates (run_date, due dates, "today") are in Asia/Kolkata, computed from an
  injected java.time.Clock. Never call LocalDate.now() without a clock or zone.
- Flyway migrations are immutable once applied: add V17, V18..., never edit an old one. (V1 was changed once, before
  the first native database existed: ADR 0007.)
- Tests for an interface are contract tests named after it (RunTrigger -> RunTriggerContractTest),
  so any implementation can run them. Use a real PostgreSQL (see Commands), not H2.
- Concurrency guarantees come from the database (unique constraints, ON CONFLICT),
  not from Java synchronization.
- Constructor injection only; no field @Autowired.
- Secrets never go in code or committed files; deploy/.env is gitignored.
- Never put content from private/ into commits, logs, tests or docs: no names, companies,
  answers, tracker text or settings. The pre-commit hook (scripts/install-hooks.ps1) is a net, not a guarantee.

## Git on this machine (Windows PowerShell 5)
- Multi-line commit messages: write them to a file with [IO.File]::WriteAllText
  (no BOM), then git commit -F <file>. Inline multi-line -m breaks on quotes.
- Check git diff --cached --stat before committing.
- Each task gets a dev-log entry in docs/dev-log/ and a link in the README.
