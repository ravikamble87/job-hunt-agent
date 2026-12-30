# Job Hunt Agent

[![build](https://github.com/ravikamble87/job-hunt-agent/actions/workflows/build.yaml/badge.svg)](https://github.com/ravikamble87/job-hunt-agent/actions/workflows/build.yaml)

An agentic AI job-search assistant built on **Java 21, Spring Boot 4 and Spring AI 2**. It runs a daily routine: it checks email and calendar for the status of every application, finds new openings and hiring signals at target companies, researches each company and its likely hiring manager, and proposes the next actions on a dashboard.

**It proposes; you decide.** The agent never applies, sends, connects or replies on its own. Every outward action is a draft you approve.

> Status: **Phase 2 started.** The app imports target companies, loads the candidate profile, and runs, limits and resumes the daily run behind a Google login. The run can be watched live. Its eight steps are still placeholders with invented data: the AI features below come next. See the [build journal](docs/dev-log/).

## What it will do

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
| AI models | Claude (Anthropic / Amazon Bedrock) in production; Ollama (`qwen2.5:7b`, `nomic-embed-text`) locally |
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
├─ config-samples/             sample profile files and their format
├─ deploy/                     Docker Compose stack and its settings
├─ scripts/                    the command that starts the daily run
├─ docs/adr/                   architecture decision records: what was chosen and why
├─ docs/dev-log/               build journal: what was built, what broke, how it was fixed
└─ .github/workflows/          CI pipeline
```

## Run locally

**Prerequisites:** JDK 21, Docker Desktop (running), and optionally Ollama for local models.

```bash
git clone https://github.com/ravikamble87/job-hunt-agent.git
cd job-hunt-agent

# Build and run tests (Testcontainers starts PostgreSQL)
./mvnw -B clean verify

# Build the container image
docker build -f job-hunt-agent-app/Dockerfile -t job-hunt-agent-app:dev .
```

### Start the app and the daily run

> Being moved away from Docker: `scripts/setup-postgres.ps1` and `private/settings.yaml` are ready, `run-daily.ps1` follows. Until then the steps below do not work with the current code.

1. Copy `deploy/.env.example` to `deploy/.env` (gitignored) and fill it in:

   | Setting | Meaning |
   | --- | --- |
   | `POSTGRES_PASSWORD` | any password for the local database |
   | `POSTGRES_HOST_PORT`, `APP_HOST_PORT` | ports on this machine |
   | `TRACKER_DIR`, `TRACKER_FILE` | folder and name of the Excel tracker; mounted read-only |
   | `PROFILE_CONFIG_DIR` | private folder with `profile-facts.yaml` and `keyword-bank.yaml` ([format](config-samples/README.md)); mounted read-only |
   | `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Google OAuth client of type "Web application" with the redirect URI `http://localhost:8080/login/oauth2/code/google` |
   | `ALLOWED_EMAIL` | the only Google account that may sign in |
   | `RUN_TRIGGER_TOKEN` | at least 32 random characters; works only for starting runs |

2. With Docker Desktop running, start today's run:

   ```powershell
   .\scripts\run-daily.ps1                    # all steps
   .\scripts\run-daily.ps1 -Mode ActiveOnly   # active processes only
   ```

   Run it again to resume a failed run. The script opens the run viewer in the browser; `-NoBrowser` prevents that.

3. Open <http://localhost:8080>, sign in, and import the tracker from the start page. "Check the tracker import" shows what would change without storing anything.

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

## Architecture decisions

- [ADR 0001](docs/adr/0001-jdbc-over-jpa.md): JDBC instead of JPA for persistence
- [ADR 0002](docs/adr/0002-spring-ai-over-langchain4j.md): Spring AI instead of LangChain4j
- [ADR 0003](docs/adr/0003-pgvector-in-postgres.md): embeddings in PostgreSQL with pgvector (superseded by 0007)
- [ADR 0004](docs/adr/0004-propose-only.md): the agent proposes, the user decides
- [ADR 0005](docs/adr/0005-hybrid-browser-automation.md): APIs first, read-only browser automation for LinkedIn
- [ADR 0006](docs/adr/0006-utc-jvm-business-dates-in-india.md): JVM in UTC, business dates in India
- [ADR 0007](docs/adr/0007-postgresql-15-without-pgvector.md): native PostgreSQL 15, without pgvector for now

## Author

**Ravi Kamble** · [LinkedIn](https://www.linkedin.com/in/ravikamble87) · [GitHub](https://github.com/ravikamble87)