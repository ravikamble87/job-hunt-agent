# Dev log: Phase 0, Task 1 — container image

**Date:** 2026-12-09
**Outcome:** multi-stage Docker image builds; runtime image 136 MB, cold build 17 s.

## What was set up

- POM clean-up: removed leftover comments, duplicate `java.version` and empty Initializr placeholders.
- Test database pinned to `pgvector/pgvector:pg17` (same engine as production) instead of `postgres:latest`.
- Domain enums: `RunMode`, `RunStatus`, `ProcessStage`.
- `job-hunt-agent-app/Dockerfile` with three stages:
  1. `build` on `eclipse-temurin:21-jdk`: copies the wrapper and the three POMs first, then module sources, and packages with a BuildKit cache mount on `/root/.m2`.
  2. `extract`: `java -Djarmode=tools -jar app.jar extract --layers --launcher` splits the jar into Spring Boot layers.
  3. runtime on `eclipse-temurin:21-jre`: non-root user, layers copied least- to most-frequently changed, exec-form entrypoint via `JarLauncher`.
- `.dockerignore` keeps `target/`, `.git/`, `.idea/`, `docs/` and `deploy/` out of the build context.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | First Dockerfile draft could not build the modules | Only the root `pom.xml` was copied, and `COPY src` pointed at a root `src/` that does not exist | Copy each module's `pom.xml` and `src/` into matching paths |
| 2 | `mvn dependency:go-offline` unsuitable here | In a multi-module build it tries to download the sibling `job-hunt-agent-domain:0.1.0-SNAPSHOT` from Maven Central, and it misses plugins resolved later in the lifecycle | Dropped it; BuildKit cache mount on `/root/.m2` caches dependencies between builds without adding them to any image layer |
| 3 | `RUN extract: java ...` invalid | A stage label was written as a command | Made `extract` its own `FROM ... AS extract` stage |
| 4 | Entrypoint would not start the JVM | Exec-form `ENTRYPOINT` had all JVM options in one string, so Java sees one unknown option | One array element per argument |
| 5 | Single-stage image shipped JDK, Maven, sources and `~/.m2` | No stage separation | Multi-stage: JDK only in `build`, JRE only at runtime |
| 6 | Multi-line `git commit -m` broke in PowerShell; message read as file paths | Windows PowerShell 5 mangles native arguments containing double quotes | Write the message to a file and use `git commit -F` |
| 7 | Commit message started with an invisible character | `Set-Content -Encoding utf8` in PowerShell 5 writes a byte-order mark | Write files with `[IO.File]::WriteAllText` (UTF-8 without BOM) |

## Decisions

- **JRE-only runtime image, non-root user**: smaller, fewer CVEs, compatible with Kubernetes `runAsNonRoot`.
- **Layer order** dependencies → spring-boot-loader → snapshot-dependencies → application, so a code change rebuilds and pushes only the small last layer.
- **BuildKit cache mount over `go-offline`**. Known limitation: the mount is empty on fresh CI runners; CI will either build the jar with `setup-java` Maven caching or use buildx cache export.
- **Exec-form entrypoint**: Java runs as PID 1 and receives SIGTERM, so graceful shutdown works under Kubernetes.
- **`-XX:MaxRAMPercentage=75`**: container-aware heap sizing with headroom for metaspace, threads and direct buffers.
- **`-Duser.timezone=UTC`** in the image, matching the test setup.

## How to reproduce

```powershell
docker build -f job-hunt-agent-app/Dockerfile -t job-hunt-agent-app:dev .
docker images job-hunt-agent-app
```

The container needs PostgreSQL to start (Flyway runs at startup); running it comes with the Docker Compose stack in Task 2.

## Next

`ActionStatus` enum, GitHub Actions build, README, then Task 2: Docker Compose stack, first Flyway migration and the run-lock service.