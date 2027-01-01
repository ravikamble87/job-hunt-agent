# Job Hunt Agent

[![build](https://github.com/ravikamble87/job-hunt-agent/actions/workflows/build.yaml/badge.svg)](https://github.com/ravikamble87/job-hunt-agent/actions/workflows/build.yaml)

An AI job-search assistant for Windows, built on **Java 21, Spring Boot 4 and Spring AI 2**. Once a day it refreshes the profile on job portals, finds and scores jobs, reads hiring posts, researches companies and writes drafts to the right people. The results wait on a simple dashboard.

**You approve, then it acts, within daily limits.** By default nothing is applied to and nothing is sent before you say yes. ([Why](docs/adr/0009-approve-then-act.md))

> Status: **everything in the plan is built and tested with invented websites.** Search and applying on Naukri were also seen working live. The other portals, LinkedIn and Gmail [need live tuning](docs/portals.md). See the [final report](docs/final-report.md).

## What it does

- **Job portals:** one agent per portal, several at once. The same job on two portals is one application.
- **LinkedIn:** hiring posts, jobs and people at target companies; one slow visitor that stops at the first warning.
- **Drafts:** connection notes, messages and e-mails that use only your own facts.
- **Contacts & Actions:** edit, approve or reject each one, or approve all that you see.
- **Checks:** rules and a second model check the work of every agent.
- **Cost control:** free models first, a ledger of every call, and a hard monthly limit.
- **Daily Excel file** in the form of your own tracker, which is never changed.

LinkedIn and some portals forbid automation and may restrict your account. Each one can be switched off in `portals.yaml`.

How it works, with a diagram of the day: [architecture](docs/architecture.md).

## Tech stack

| Area | Technology |
| --- | --- |
| Language and framework | Java 21, Spring Boot 4.1, Spring AI 2 |
| Data | PostgreSQL 15, Flyway migrations, Spring Data JDBC |
| AI models | Claude through the Claude Code program and a subscription, Ollama (`qwen2.5:7b`) through Spring AI, optionally Gemini; no API key needed |
| Security | Spring Security: Google login (OpenID Connect) for one account, token for the run trigger |
| Desktop | jpackage, system tray, Edge app window |
| Browser and files | Playwright with the installed Chrome, Apache POI |
| Testing | JUnit 5, Testcontainers, contract tests per interface, pages tested in a real Chrome |
| Containers | Multi-stage Dockerfile, layered Spring Boot jar, non-root JRE runtime |
| CI | GitHub Actions: Maven verify, then Docker image build |

## Project structure

```text
job-hunt-agent/
├─ pom.xml                     parent POM: Spring Boot parent, Spring AI BOM, Java 21
├─ job-hunt-agent-domain/      domain enums and records
├─ job-hunt-agent-app/         Spring Boot application and Dockerfile
├─ private.example/            example of the private folder: settings, profile files
├─ deploy/                     optional Docker Compose stack
├─ scripts/                    setup, sign-in, Windows program, daily run and Git hooks
├─ docs/architecture.md        how the parts work together
├─ docs/adr/                   architecture decision records: what was chosen and why
├─ docs/dev-log/               build journal: what was built, what broke, how it was fixed
└─ .github/workflows/          CI pipeline
```

## Run locally

**Prerequisites:** Windows, JDK 21, PostgreSQL 15 and Google Chrome. Docker is not needed to run the app; the tests use it only where no local test database is set up.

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

4. In the [Google Cloud console](https://console.cloud.google.com), create an OAuth client of the type "Web application" and put its id and secret into `private/config/secrets.yaml`. Add both redirect addresses:

   ```text
   http://localhost:8080/login/oauth2/code/google
   http://localhost:8080/api/gmail/callback
   ```

   Turn on the **Gmail API** there as well, and add the scopes `gmail.send` and `gmail.readonly`. While the consent screen is in "Testing", Google ends the Gmail permission after 7 days; choose "Publish app" to avoid that.

5. Get the free local models from [Ollama](https://ollama.com). The second one checks the work of the first:

   ```powershell
   ollama pull qwen2.5:7b
   ollama pull llama3.1:8b
   ```

   For Claude, install [Claude Code](https://claude.com/claude-code) and sign in once. The app uses your plan, not an API key.

6. Sign in once to Google, LinkedIn and the job portals, in the app's own Chrome profile. The app never sees a password:

   ```powershell
   .\scripts\sign-in.ps1
   ```

### Install it on Windows

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\install-windows.ps1     # install or update
powershell -ExecutionPolicy Bypass -File .\scripts\uninstall-windows.ps1   # remove; private and the database stay
```

The app then starts at every logon, with an icon next to the clock, and runs once a day. `run.autoStartAtLogon: false` in the settings turns the automatic run off. Then open the dashboard, sign in, and choose "Connect Gmail" and "Import my companies" on the Settings page.

An installer (`.exe`) is built only if [WiX](https://wixtoolset.org) is installed. The program does not need it.

### Start it without installing

```powershell
.\scripts\run-daily.ps1         # builds and starts the app and today's run
.\scripts\run-daily.ps1 -Stop   # stops the app, e.g. after changing a setting
```

Run it again to go on with a run that has gaps. The `Dockerfile` and `deploy/docker-compose.yaml` are optional.

## Not built

Search over past documents (RAG), status from Google Calendar, and running in the cloud.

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
- [First run fixes](docs/dev-log/2027-01-01-phase-2-first-run-fixes.md): one message instead of nine when Chrome is busy, old ticks that were already applied to, and a check that sees the whole text
- [Portals seen live](docs/dev-log/2027-01-01-phase-2-portals-seen-live.md): real job links instead of menus, scores without a second opinion, and every page that was not understood is kept
- [The date on Instahyre](docs/dev-log/2027-01-01-phase-2-instahyre-date.md): "Jan 01" is today too, so the resume is uploaded once
- [Weekday by skill](docs/dev-log/2027-01-01-phase-2-weekday-by-skill.md): the public filter instead of a search box that needs an account
- [Choices in the chat of Naukri](docs/dev-log/2027-01-01-phase-2-naukri-choices.md): questions with choices are answered although a hidden text box is there
- [One clear button to apply](docs/dev-log/2027-01-01-phase-2-one-apply-button.md): the app looks for it before it reserves the job, so "not sure" stays rare
- [One search on Indeed](docs/dev-log/2027-01-01-phase-2-one-search-on-indeed.md): the site refuses the second one, and then no job was opened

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
- [ADR 0012](docs/adr/0012-independent-phases.md): five independent phases instead of eight steps
- [ADR 0013](docs/adr/0013-approve-all.md): "Approve all", for what is on the screen
- [ADR 0014](docs/adr/0014-windows-shell-around-a-web-app.md): a Windows shell around a web app

## Author

**Ravi Kamble** · [LinkedIn](https://www.linkedin.com/in/ravikamble87) · [GitHub](https://github.com/ravikamble87)
