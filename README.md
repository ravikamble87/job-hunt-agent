# Job Hunt Agent

[![build](https://github.com/ravikamble87/job-hunt-agent/actions/workflows/build.yaml/badge.svg)](https://github.com/ravikamble87/job-hunt-agent/actions/workflows/build.yaml)

An agentic AI job-search assistant built on **Java 21, Spring Boot 4 and Spring AI 2**. It runs a daily routine: it checks email and calendar for the status of every application, finds new openings and hiring signals at target companies, researches each company and its likely hiring manager, and proposes the next actions on a dashboard.

**You approve, then it acts, within daily caps.** By default the agent applies only to jobs you have ticked, and no message goes to a person until you have approved its text. ([Why](docs/adr/0009-approve-then-act.md); applying and sending are not built yet.)

> Status: **Phase 2 started.** The app imports target companies, loads the candidate profile, and runs, limits and resumes the daily run behind a Google login. The run can be watched live. Its eight steps are still placeholders with invented data: the AI features below come next. See the [build journal](docs/dev-log/).

## What it will do

The target and what exists of it: [architecture](docs/architecture.md).

- **Morning sweep** of job portals: search, score, apply to approved jobs, and list the ones to apply to by hand.
- **Finding the right people** for the best jobs, with email drafts that you send.
- **Daily run** once a day (run lock), in FULL or ACTIVE-ONLY mode. Started with one command; automatic starts come later.
- **Status tracking** from Gmail and Calendar: interviews, assessments, rejections, follow-ups due.
- **Signal discovery** from company careers pages before roles reach job portals.
- **Deep research** on new companies and likely hiring managers, with RAG over the candidate's own resume and past research.
- **Action items** with drafts and a status per item: Proposed, Approved, Sent, Done, Postponed, Skipped, Overtaken, Stale.
- **Guardrails:** typed structured output, fact validators that block invented skills or experience, defences against prompt injection from scraped job descriptions, an LLM judge.
- **Cost control:** one LLM gateway with a token-level cost ledger, budget alerts and a hard stop.

## Tech stack

| Area | Technology |
| --- | --- |
| Language and framework | Java 21, Spring Boot 4.1, Spring AI 2 |
| Data | PostgreSQL 15, Flyway migrations, Spring Data JDBC |
| AI models | Claude through the Claude Code program and a subscription, Ollama (`qwen2.5:7b`) through Spring AI, optionally Gemini; no API key needed |
| Security | Spring Security: Google login (OpenID Connect) for one account, token for the run trigger |
| Testing | JUnit 5, Testcontainers |
| Containers | Multi-stage Dockerfile, layered Spring Boot jar, non-root JRE runtime |
| CI | GitHub Actions: Maven verify, then Docker image build |
| Planned | Redis, Kafka, Resilience4j, OpenTelemetry + Grafana, AWS (EKS, RDS, S3, Bedrock), Helm, Argo CD, Terraform |

## Project structure

```text
job-hunt-agent/
├─ pom.xml                     parent POM: Spring Boot parent, Spring AI BOM, Java 21
├─ job-hunt-agent-domain/      domain enums and records
├─ job-hunt-agent-app/         Spring Boot application and Dockerfile
├─ private.example/            example of the private folder: settings, profile files
├─ deploy/                     optional Docker Compose stack
├─ scripts/                    database setup, daily run and Git hooks
├─ docs/architecture.md        the target architecture, and what of it is built
├─ docs/adr/                   architecture decision records: what was chosen and why
├─ docs/dev-log/               build journal: what was built, what broke, how it was fixed
└─ .github/workflows/          CI pipeline
```

## Run locally

**Prerequisites:** JDK 21 and PostgreSQL 15 on Windows, and optionally Ollama for local models. Docker is not needed to run the app; the tests use it only where no local test database is set up.

```bash
git clone https://github.com/ravikamble87/job-hunt-agent.git
cd job-hunt-agent

# Build and run tests
./mvnw -B clean verify

# Build the container image
docker build -f job-hunt-agent-app/Dockerfile -t job-hunt-agent-app:dev .
```

### First-time setup

**The folder `private` is never committed.** It holds your settings, passwords, resume, tracker and sign-ins; Git ignores it and a pre-commit hook blocks it.

1. Create it from the example, and turn the hook on:

   ```powershell
   Copy-Item -Recurse private.example private
   .\scripts\install-hooks.ps1
   ```

2. Put your own files into `private/input` and your values into `private/config` ([what goes where](private.example/README.md)). Every setting is explained in its file and has a default; the few required ones are marked.

3. In PowerShell as administrator, prepare the database. This writes the connection into `private/config/secrets.yaml`:

   ```powershell
   powershell -ExecutionPolicy Bypass -File .\scripts\setup-postgres.ps1
   ```

4. Sign in once to Google, LinkedIn and the job portals, in the app's own Chrome profile. The app never sees a password:

   ```powershell
   .\scripts\sign-in.ps1
   ```

### Start the app and the daily run

1. Start today's run:

   ```powershell
   .\scripts\run-daily.ps1                    # all steps
   .\scripts\run-daily.ps1 -Mode ActiveOnly   # active processes only
   .\scripts\run-daily.ps1 -Stop              # stop the app, e.g. after changing a setting
   ```

   Run it again to resume a failed run. The script opens the run viewer in the browser; `-NoBrowser` prevents that.

2. Open <http://localhost:8080>, sign in, and import the tracker from the page "Tools". "Check the tracker import" shows what would change without storing anything.

The `Dockerfile` and `deploy/docker-compose.yaml` are optional and not part of the daily run.

## Roadmap

| Phase | Scope | Status |
| --- | --- | --- |
| 0 | Multi-module build, container image, CI | Done |
| 0 | Docker Compose stack, database schema, daily run lock | Done |
| 1 | Tracker import, candidate profile and keyword bank, run lifecycle with resume, run command, read endpoints, Google login | Done |
| 2–3 | Daily brief: status check, next-step drafts, structured output, fact validators, cost gateway, dashboard | Planned (Core MVP) |
| 3 | RAG on pgvector, careers-page watcher, injection defences, token and latency metrics | Planned (Core MVP) |
| Later | Automatic daily start on Windows, Kafka with outbox, portal profile refresh, LinkedIn research, AWS EKS with Helm and Argo CD, Terraform | Planned |

## Build journal

This project is built from scratch, step by step. Each entry in [`docs/dev-log/`](docs/dev-log/) records what was set up, the issues hit, their root causes and the fixes:

- [Project skeleton](docs/dev-log/2026-12-09-phase-0-project-skeleton.md): multi-module Maven, Spring Boot 4 parent chain, the PostgreSQL `Asia/Calcutta` timezone issue
- [Container image](docs/dev-log/2026-12-09-phase-0-container-image.md): multi-stage build, layered jar, BuildKit cache mount
- [CI pipeline](docs/dev-log/2026-12-11-phase-0-ci-pipeline.md): GitHub Actions build and image jobs
- [Run lock](docs/dev-log/2026-12-18-phase-0-run-lock.md): one run per Indian calendar day through a unique constraint, contract tests with a controlled clock
- [CI actions upgrade](docs/dev-log/2026-12-18-phase-0-ci-actions-upgrade.md): GitHub Actions moved to their Node 24 majors
- [Company schema](docs/dev-log/2026-12-18-phase-0-company-schema.md): target companies and S.M.A.R.T hiring signals, with `CHECK` lists tested against the Java enums
- [Tracker import](docs/dev-log/2026-12-19-phase-1-tracker-import.md): read-only Excel import with a dry run, idempotent upserts and a report of everything it could not read
- [Candidate profile](docs/dev-log/2026-12-19-phase-1-candidate-profile.md): profile and keyword bank from a private folder, strictly validated at startup
- [Run lifecycle](docs/dev-log/2026-12-19-phase-1-run-lifecycle.md): steps on virtual threads, a 30-minute limit, and a resume that repeats only unfinished steps
- [Run command](docs/dev-log/2026-12-19-phase-1-run-command.md): one PowerShell command that starts the app in Compose and triggers the run
- [Read endpoints](docs/dev-log/2026-12-19-phase-1-read-endpoints.md): companies with filters and paging, today's run and its steps
- [Security](docs/dev-log/2026-12-19-phase-1-security.md): Google login for one account, and a token that can only trigger runs
- [Phase 1 summary](docs/dev-log/2026-12-19-phase-1-summary.md): what was built, the checklist, and where Phase 2 starts
- [Run viewer](docs/dev-log/2026-12-20-phase-2-run-viewer.md): an event journal and a simple live page over Server-Sent Events
- [Local setup](docs/dev-log/2026-12-30-phase-2-local-setup.md): one private settings file, and native PostgreSQL 15 instead of Docker
- [Language models](docs/dev-log/2026-12-30-phase-2-llm-gateways.md): Claude, Ollama and Gemini behind one client with a ledger, a daily cap and pauses
- [Target architecture](docs/dev-log/2026-12-30-phase-2-target-architecture.md): the sweep, the people search and the guardrails, written down before they are built
- [Claims and caps](docs/dev-log/2026-12-30-phase-2-claims-and-caps.md): no job applied to twice and no daily cap exceeded, guaranteed by the database
- [Scoring and answers](docs/dev-log/2026-12-30-phase-2-scoring-and-answers.md): how well a job fits, and screening questions answered only from a file
- [Naukri search](docs/dev-log/2026-12-30-phase-2-naukri-search.md): a browser with its own profile looks for jobs, reads them slowly and stops at every captcha
- [Today page](docs/dev-log/2026-12-30-phase-2-today-page.md): a menu, stages to fold, a table of jobs with ticks, and a faster search
- [Applying on Naukri](docs/dev-log/2026-12-30-phase-2-applying.md): only ticked jobs, claimed before the click, and never tried twice when the result is unclear
- [Export and tracker copy](docs/dev-log/2026-12-31-phase-2-export-and-tracker-copy.md): the list of jobs as a file, and a daily copy of the tracker that never touches the original
- [2026-12-31: the complete build](docs/dev-log/2026-12-31-phase-2-complete-build.md) and the [audit](docs/dev-log/2026-12-31-audit.md) before it

## Architecture decisions

- [ADR 0001](docs/adr/0001-jdbc-over-jpa.md): JDBC instead of JPA for persistence
- [ADR 0002](docs/adr/0002-spring-ai-over-langchain4j.md): Spring AI instead of LangChain4j
- [ADR 0003](docs/adr/0003-pgvector-in-postgres.md): embeddings in PostgreSQL with pgvector (superseded by 0007)
- [ADR 0004](docs/adr/0004-propose-only.md): the agent proposes, the user decides (superseded by 0009)
- [ADR 0005](docs/adr/0005-hybrid-browser-automation.md): APIs first, read-only browser automation for LinkedIn
- [ADR 0006](docs/adr/0006-utc-jvm-business-dates-in-india.md): JVM in UTC, business dates in India
- [ADR 0007](docs/adr/0007-postgresql-15-without-pgvector.md): native PostgreSQL 15, without pgvector for now
- [ADR 0008](docs/adr/0008-llm-without-an-api-key.md): language models without an API key
- [ADR 0009](docs/adr/0009-approve-then-act.md): the user approves, then the agent acts, within caps
- [ADR 0010](docs/adr/0010-postgresql-is-the-record.md): PostgreSQL is the record, Excel is a copy
- [ADR 0011](docs/adr/0011-contact-data-and-email.md): contact data and emails to people

## Author

**Ravi Kamble** · [LinkedIn](https://www.linkedin.com/in/ravikamble87) · [GitHub](https://github.com/ravikamble87)
