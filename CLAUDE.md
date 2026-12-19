# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

An agentic job-search assistant (Java 21, Spring Boot 4.1, Spring AI 2). A once-a-day run checks application status, finds openings, researches companies and proposes next actions. **Core product rule: it proposes, the user decides.** The agent never applies, sends, connects or replies on its own; every outward action is a draft awaiting approval.

Status: Phase 0 (foundation). The build, container image, CI, domain enums, database schema (V1 core, V2 companies) and the once-a-day run lock (`RunTrigger`, `POST /api/runs/trigger`) exist. Triggering only records a `RUNNING` row; no run steps execute yet. The Spring AI BOM is imported but no Spring AI dependency is used. The README describes much that is planned; check the code before assuming a feature exists.

## Commands

Run everything from the repository root; the modules depend on the parent POM and each other. Tests need Docker running (Testcontainers).

```bash
# Build and run all tests (CI runs the same without clean)
./mvnw -B clean verify

# Single test class or method; the second -D stops modules without a match from failing
./mvnw -B -pl job-hunt-agent-app -am test "-Dtest=JobHuntAgentAppApplicationTests#contextLoads" "-Dsurefire.failIfNoSpecifiedTests=false"

# Container image (the build context is the root, not the app module)
docker build -f job-hunt-agent-app/Dockerfile -t job-hunt-agent-app:dev .

# Local stack: Postgres/pgvector, Redis, Grafana LGTM (copy deploy/.env.example to deploy/.env first)
docker compose -f deploy/docker-compose.yaml up -d
```

Keep the quotes around `-D` arguments containing dots: Windows PowerShell splits them otherwise. No linter is configured.

To run the app, either:

- Run `TestJobHuntAgentAppApplication` (test sources), which starts its own throwaway Postgres through Testcontainers.
- Run `JobHuntAgentAppApplication` against the Compose Postgres. `DB_PASSWORD` is required; `DB_PORT`, `DB_NAME` and `DB_USER` have defaults. The app does not read `deploy/.env`, so these must match its `POSTGRES_*` values; in particular, set `DB_PORT` if `POSTGRES_HOST_PORT` is not 5432 (5432 is blocked on the Windows dev host).

`JobHuntAgentAppApplication` also needs `PROFILE_CONFIG_DIR`, the folder with the two profile YAML files (`config-samples` works). The test application and all tests use `config-samples` through a path relative to the module, so its working directory must be `job-hunt-agent-app`.

Pass `-Duser.timezone=UTC` as a JVM option for both (see below).

## Architecture

- `job-hunt-agent-domain`: plain jar of domain enums (and later records), with no Spring dependencies.
- `job-hunt-agent-app`: the Spring Boot application; depends on domain. Persistence is Spring Data JDBC (not JPA), with the schema owned by Flyway in `src/main/resources/db/migration`.

The V1 schema encodes most of the intended design:

- `daily_run`: the `UNIQUE (run_date)` constraint **is** the once-a-day run lock.
- `run_step`: steps 1-8 of a run, with input, output, evidence and guardrail results as `jsonb`, plus prompt version and cost.
- `action_item`: proposed actions with their drafts. They outlive the run that created them (`ON DELETE SET NULL`), whereas run steps cascade.
- `llm_cost_ledger` and `budget`: every LLM call is meant to go through a single gateway that writes a ledger row and enforces the budget (alert at `alert_pct`, refuse calls at 100% when `hard_stop`). Costs are in INR.

The V2 schema adds `company` (latest scores and bucket, unique on `lower(name)`) and `company_signal` (accumulating S.M.A.R.T signals). No code reads or writes them yet.

## Conventions

- **Enum values live in two places.** Enum-like columns are `varchar` + `CHECK`, mirroring the Java enums in the domain module. Changing an enum such as `RunStatus` (used by both `daily_run` and `run_step`) or `ActionStatus` needs a new Flyway migration that updates the `CHECK` constraints.
- **The JVM runs in UTC everywhere.** Instants are `timestamptz`, converted to IST only for display. On Windows the JVM otherwise reports `Asia/Calcutta`, which PostgreSQL rejects (`invalid value for parameter "TimeZone"`). Surefire and the Dockerfile already set the flag; IDE and manual runs must set it themselves.
- **SQL style:** `bigint` identity keys and explicitly named constraints and indexes (`pk_`, `fk_`, `uq_`, `ck_`, `ix_`).
- **New Maven modules** must also be added to the Dockerfile, which copies each module's `pom.xml` and `src/` individually.
- **The Postgres image** (`pgvector/pgvector:pg17`) is set in both `TestcontainersConfiguration` and `deploy/docker-compose.yaml`; keep them the same.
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
- Flyway migrations are immutable once applied: add V2, V3..., never edit V1.
- Tests for an interface are contract tests named after it (RunTrigger -> RunTriggerContractTest),
  so any implementation can run them. Use Testcontainers, not H2.
- Concurrency guarantees come from the database (unique constraints, ON CONFLICT),
  not from Java synchronization.
- Constructor injection only; no field @Autowired.
- Secrets never go in code or committed files; deploy/.env is gitignored.

## Git on this machine (Windows PowerShell 5)
- Multi-line commit messages: write them to a file with [IO.File]::WriteAllText
  (no BOM), then git commit -F <file>. Inline multi-line -m breaks on quotes.
- Check git diff --cached --stat before committing.
- Each task gets a dev-log entry in docs/dev-log/ and a link in the README.
