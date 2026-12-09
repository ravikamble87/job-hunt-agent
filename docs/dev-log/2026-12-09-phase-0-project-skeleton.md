# Dev log: Phase 0, Task 1 — project skeleton

**Date:** 2026-12-09
**Outcome:** `./mvnw -B clean verify` passes; multi-module Maven build with a Spring Boot 4 app and a Testcontainers-backed context test.

This project is built from scratch, step by step. Each dev-log entry records what was set up, what broke, why it broke, and how it was fixed, so the history explains the decisions behind the code.

## What was set up

- Repository renamed from `jobpilot` to `job-hunt-agent` (clearer to readers; signals the agentic-AI scope).
- Multi-module Maven build:
  - `job-hunt-agent-parent` (root `pom.xml`): inherits `spring-boot-starter-parent` 4.1.1, imports the Spring AI BOM 2.0.1, manages the domain module version, sets Java 21.
  - `job-hunt-agent-domain`: plain jar for domain records and enums.
  - `job-hunt-agent-app`: Spring Boot app generated with Spring Initializr (Web MVC, Actuator, Validation, Data JDBC, Flyway, PostgreSQL, Testcontainers).
- Maven wrapper moved to the repository root so every module builds with the same Maven version.
- Local model runtime: Ollama with `qwen2.5:7b` (chat) and `nomic-embed-text` (embeddings).

## Environment

| Tool | Version |
| --- | --- |
| OS | Windows 11 |
| JDK | Eclipse Temurin 21.0.12.1 |
| Maven (wrapper) | 3.10.2 |
| Spring Boot | 4.1.1 |
| Spring AI BOM | 2.0.1 |

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | `ollama : The term 'ollama' is not recognized` | Ollama not installed / shell opened before install, so PATH was stale | Installed Ollama, opened a new non-admin PowerShell |
| 2 | IntelliJ sync failed: `Guice/MissingImplementation: No implementation for ArtifactHandlerManager`; dependencies shown in red | IntelliJ's Maven importer did not match the Maven version in use, and only the app module had been imported (no parent POM yet) | Set IntelliJ to use the Maven wrapper (or bundled Maven 3), imported the root `pom.xml` as the Maven project, reloaded |
| 3 | `there is no POM in this directory (D:\code\job-hunt-agent)` | Root parent POM had not been created yet | Added the root `pom.xml` with `<packaging>pom</packaging>` and both modules |
| 4 | 15 x `'dependencies.dependency.version' ... is missing` | App pointed at the new root parent, but the root did not inherit `spring-boot-starter-parent`, so Boot-managed versions were unknown | Added the `spring-boot-starter-parent` 4.1.1 `<parent>` (with empty `<relativePath/>`) to the root POM; removed the app's own `groupId`/`version` so both are inherited |
| 5 | `'artifactId' is missing` in `job-hunt-agent-app/pom.xml` | The module's own `<artifactId>` was removed along with the inherited `groupId`/`version` | Restored `<artifactId>job-hunt-agent-app</artifactId>` after the `<parent>` block |
| 6 | Flyway startup failed: `FATAL: invalid value for parameter "TimeZone": "Asia/Calcutta"` | On Windows the JVM reports the legacy zone ID `Asia/Calcutta`; the JDBC driver sends it to PostgreSQL in the container, which rejects it (current ID is `Asia/Kolkata`) | Tests run the JVM in UTC via Surefire `<argLine>-Duser.timezone=UTC</argLine>` in the root POM |

## Decisions

- **The JVM runs in UTC everywhere** (tests, local runs, containers). Timestamps are stored as `timestamptz` and converted to IST only for display. This keeps behaviour identical on a Windows laptop, in GitHub Actions and on AWS, and avoids host-specific zone IDs.
- **Spring AI BOM pinned to 2.0.1**, a known published release; upgrade deliberately later.
- **Build from the repository root only.** Module builds depend on the parent and sibling modules.

## How to reproduce

```powershell
git clone https://github.com/ravikamble87/job-hunt-agent.git
cd job-hunt-agent
./mvnw -B clean verify   # Docker Desktop must be running (Testcontainers)
```

## Next

Domain enums, multi-stage Dockerfile, GitHub Actions build, then Task 2: Docker Compose stack and the first Flyway migration.
