# Dev log: Phase 0, Task 1 — CI pipeline

**Date:** 2026-12-11
**Outcome:** GitHub Actions runs Maven verify (with Testcontainers) and a Docker image build on every push and pull request; both jobs green.

## What was set up

- `.github/workflows/build.yaml`, triggered on push and pull request to `master`, plus manual runs.
- Job `verify`: Temurin JDK 21 with Maven cache, `./mvnw -B verify`, Surefire reports uploaded only when tests fail.
- Job `docker` (runs only after `verify` passes): Buildx image build from the multi-stage Dockerfile, no push, layers cached in GitHub's cache (`type=gha`).
- Least privilege (`permissions: contents: read`), `concurrency` cancels superseded runs, 20-minute job timeouts.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | IntelliJ generated a Qodana workflow instead of a build | IDE template for static analysis; no JDK, no build, needs a `QODANA_TOKEN` secret and write permissions | Replaced with a build workflow; Qodana kept for later as a separate PR-only workflow |
| 2 | First run failed instantly: "This workflow graph cannot be shown", no jobs | The committed `build.yaml` was empty (0 bytes): the file was staged before its content was saved | Committed the saved file; now check `git diff --cached --stat` before every commit |

## Decisions

- **Tests gate the image:** `docker` needs `verify`, so no image is built from failing code.
- **GitHub Actions layer cache** compensates for the BuildKit cache mount being empty on fresh runners.
- **Image is built, not pushed**; pushing to ECR comes with the AWS phase.

## Next

README with build badge, then Task 2: Docker Compose stack, first Flyway migration, run-lock service, first ADRs.