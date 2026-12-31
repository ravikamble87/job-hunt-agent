# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

An agentic job-search assistant (Java 21, Spring Boot 4.1, Spring AI 2). A once-a-day run checks application status, finds openings, researches companies and proposes next actions. **Core product rule: the user approves, then the agent acts, within caps** (ADR 0009). It applies only to ticked jobs unless `apply.mode` is `AUTO`, and nothing goes to a person without approval of that message. Applying works for Naukri (questions in its chat not yet seen live); sending is not built. The target, with built and planned parts marked: `docs/architecture.md`.

Status: Phase 1 is done, Phase 2 (GenAI) has started with the run viewer. Working: tracker import, candidate profile, run lifecycle with resume, live run viewer, read endpoints, Google login. The eight run steps are placeholders. Models can be called (`llm` package), but no step does so yet. The README also describes planned features; check the code before assuming one exists. Progress and agreed decisions: `docs/phase-2-progress.md` and `docs/phase-1-progress.md`.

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
```

Keep the quotes around `-D` arguments containing dots: Windows PowerShell splits them otherwise. No linter is configured.

To run the app from the IDE, either:

- Run `TestJobHuntAgentAppApplication` (test sources, working directory `job-hunt-agent-app`): a throwaway database, dummy login values and the sample profile, so Google login does not work there.
- Run `JobHuntAgentAppApplication` with the repository root as working directory. It reads `private/config`; environment variables such as `JOBHUNT_SERVER_PORT` override it.

Pass `-Duser.timezone=UTC` as a JVM option for both (see below).

## Architecture

- `job-hunt-agent-domain`: plain jar of domain enums (and later records), with no Spring dependencies.
- `job-hunt-agent-app`: the Spring Boot application; depends on domain. Persistence is Spring Data JDBC (not JPA), with the schema owned by Flyway in `src/main/resources/db/migration`.

The V1 schema encodes most of the intended design:

- `daily_run`: the `UNIQUE (run_date)` constraint **is** the once-a-day run lock.
- `run_step`: steps 1-8 of a run, with input, output, evidence and guardrail results as `jsonb`, plus prompt version and cost.
- `action_item`: proposed actions with their drafts. They outlive the run that created them (`ON DELETE SET NULL`), whereas run steps cascade.
- `llm_cost_ledger`: one row per model call, written by `LlmClient` before the call so that running calls count towards the daily cap. `budget` is not enforced: no provider is paid per call (ADR 0008).

The V2 schema adds `company` (latest scores and bucket, unique on `lower(name)`) and `company_signal` (accumulating S.M.A.R.T signals). V3 adds the run deadline and the error and attempt number of a step. V4 adds `run_event`, the journal of a run, numbered per run through `daily_run.last_event_seq`. V5 adds task type, outcome and duration to the ledger. V6 adds `job_posting`, `application_claim` (`UNIQUE (fingerprint)` **is** the guarantee against applying twice) and `daily_counter`. V7 adds the score of a posting. V8 adds `portal_run` (one running search per portal) and its journal. V9 adds what a search is doing right now and the decision of the user about a posting. V10 adds the purpose of a portal run (search or apply) and why a job was left to the user.

Packages in the app module:

- `run`: `RunTrigger` claims or resumes the day; `DailyRunOrchestrator` executes the `Step` beans in `DailyStep` order on virtual threads. The first failure or the 30-minute deadline ends the run. Every write checks that the attempt still owns the run. A real step replaces its bean in `PlaceholderStepsConfig`.
- `run`, viewer: steps tell their story through `StepContext` (`say`, `detail`, ...), in words a child understands; `RunEventJournal` stores it and `RunEventStreams` sends it to `static/run.html`. The texts of the steps are in `DailyStep`.
- `llm`: `LlmClient` is the only way to a model; it chooses it, keeps limits, writes the ledger and the `PROMPT`/`MODEL_REPLY` events. Behind it one `LlmGateway` per provider (Claude CLI, Ollama, Gemini).
- `sweep`: the morning sweep, in progress. An agent calls `ApplicationClaims.reserve` before it applies, and afterwards `confirm`, `markUnconfirmed` or `release`. Lock order: claim, portal counter, total.
- `sweep`, scoring: `RuleJobScorer` with the words of the settings, then `BorderlineJobScorer` asks a model about 6 to 8.
- `sweep`, searching: `PortalSearch` does what all portals share, a `PortalJobSearchAgent` knows the pages of one, `ChromePortalBrowser` does all Playwright calls on one thread and stops at captchas and sign-ins (`PortalGate`). A `PortalTab` only returns HTML; only an `ApplyTab` can click and type. The model scores on a second thread during the pauses. At most two jobs per company are opened.
- `sweep`, applying: `PortalApply` takes the ticked jobs. A `PortalApplier` first prepares (clicks nothing), then the job is claimed, then it submits. Any error after the claim is `UNCONFIRMED` and never retried. `AppliedElsewhere` first claims what other tools applied to; if their lists cannot be read, nothing is sent. `scripts/sign-in.ps1` opens the profile for the user to sign in.
- `sweep`, files: `JobFileWriter` has the columns of the export and of the job tab in the `TrackerCopy`. The copy is written at the end of each run on a portal, one per day in `private/output/tracker-copies`; the original tracker is only read, never written.
- Pages: `static/index.html` (Today, the stages) and `jobs.html` (the table) share `app.js` (menu, requests, text-only elements) and `app.css`. `tools.html` has the single actions.
- `answers`: `ScreeningAnswers` answers form questions only from `private/candidate-answers.yaml`, without a model. `Unknown` means the job is left to the user.
- `tracker`: Excel import. A dry run does the real writes and rolls them back. Unclear cells are reported, never guessed.
- `profile`: the two YAML files, read and validated at startup; invalid files stop the app.
- `company`: read side of the companies.
- `security`: Google login for one account, and a stateless chain for the trigger token. Keep MockMvc's `csrf()` out of `SecurityHttpTest` (see its Javadoc).

## Conventions

- **Enum values live in two places.** Enum-like columns are `varchar` + `CHECK`, mirroring the Java enums in the domain module. Changing an enum such as `RunStatus` (used by both `daily_run` and `run_step`), `RunEventKind` or `ActionStatus` needs a new Flyway migration that updates the `CHECK` constraints.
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
- Flyway migrations are immutable once applied: add V9, V10..., never edit an old one. (V1 was changed once, before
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
