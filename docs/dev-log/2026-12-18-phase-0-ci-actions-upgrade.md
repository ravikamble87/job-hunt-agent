# Dev log: Phase 0 — GitHub Actions upgrade

**Date:** 2026-12-18
**Outcome:** every action in `.github/workflows/build.yaml` is on its latest major version, all running on Node 24.

## What changed

- `actions/checkout` v4 → v7
- `actions/setup-java` v4 → v6
- `actions/upload-artifact` v4 → v7
- `docker/setup-buildx-action` v3 → v4
- `docker/build-push-action` v6 → v7

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | CI warnings: "Node.js 20 is deprecated" and "setup-java v4 is deprecated" | The pinned majors target Node 20, which GitHub runners are retiring | Moved each action to its latest major |

## Decisions

- **`upload-artifact` upgraded too**, although CI did not warn about it: the step runs only when tests fail, so its warning stays hidden until then.
- **Major version tags, not commit SHAs**, as before: fixes arrive automatically, at the cost of trusting the publishers' tags.
- **Checked through a pull request**, because a workflow change can only be tested by running it on GitHub.

## Known limitation

A passing run does not exercise the `upload-artifact` step.
