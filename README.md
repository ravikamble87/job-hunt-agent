# Job Hunt Agent

[![build](https://github.com/ravikamble87/job-hunt-agent/actions/workflows/build.yaml/badge.svg)](https://github.com/ravikamble87/job-hunt-agent/actions/workflows/build.yaml)

An agentic AI job-search assistant built on **Java 21, Spring Boot 4 and Spring AI 2**. It runs a daily routine: it checks email and calendar for the status of every application, finds new openings and hiring signals at target companies, researches each company and its likely hiring manager, and proposes the next actions on a dashboard.

**It proposes; you decide.** The agent never applies, sends, connects or replies on its own. Every outward action is a draft you approve.

> Status: **Phase 0 — foundation.** Multi-module build, container image and CI are in place. The agent features below are being built step by step; see the [build journal](docs/dev-log/).

## What it will do

- **Daily run** at logon or 08:45 IST, once a day (run lock), in FULL or ACTIVE-ONLY mode.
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
| Data | PostgreSQL 17 with pgvector, Flyway migrations, Spring Data JDBC |
| AI models | Claude (Anthropic / Amazon Bedrock) in production; Ollama (`qwen2.5:7b`, `nomic-embed-text`) locally |
| Testing | JUnit 5, Testcontainers |
| Containers | Multi-stage Dockerfile, layered Spring Boot jar, non-root JRE runtime |
| CI | GitHub Actions: Maven verify, then Docker image build |
| Planned | Redis, Kafka, Resilience4j, Spring Security (OAuth2/JWT), OpenTelemetry + Grafana, AWS (EKS, RDS, S3, Bedrock), Helm, Argo CD, Terraform |

## Project structure

```text
job-hunt-agent/
├─ pom.xml                     parent POM: Spring Boot parent, Spring AI BOM, Java 21
├─ job-hunt-agent-domain/      domain enums and records
├─ job-hunt-agent-app/         Spring Boot application and Dockerfile
├─ docs/adr/                   architecture decision records: what was chosen and why
├─ docs/dev-log/               build journal: what was built, what broke, how it was fixed
└─ .github/workflows/          CI pipeline
```

## Run locally

**Prerequisites:** JDK 21, Docker Desktop (running), and optionally Ollama for local models.

```bash
git clone https://github.com/ravikamble87/job-hunt-agent.git
cd job-hunt-agent

# Build and run tests (Testcontainers starts PostgreSQL with pgvector)
./mvnw -B clean verify

# Build the container image
docker build -f job-hunt-agent-app/Dockerfile -t job-hunt-agent-app:dev .
```

The application needs PostgreSQL to start; a Docker Compose stack for local runs is the next step on the roadmap.

## Roadmap

| Phase | Scope | Status |
| --- | --- | --- |
| 0 | Multi-module build, container image, CI | Done |
| 0 | Docker Compose stack, database schema, daily run lock | Done |
| 1 | OAuth2 login, candidate profile and keyword bank | Planned |
| 2–3 | Daily brief: status check, next-step drafts, structured output, fact validators, cost gateway, dashboard | Planned (Core MVP) |
| 3 | RAG on pgvector, careers-page watcher, injection defences, token and latency metrics | Planned (Core MVP) |
| Later | Kafka with outbox, portal profile refresh, LinkedIn research, AWS EKS with Helm and Argo CD, Terraform | Planned |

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

## Architecture decisions

- [ADR 0001](docs/adr/0001-jdbc-over-jpa.md): JDBC instead of JPA for persistence

## Author

**Ravi Kamble** · [LinkedIn](https://www.linkedin.com/in/ravikamble87) · [GitHub](https://github.com/ravikamble87)