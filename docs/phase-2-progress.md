# Phase 2 progress

## Done

- Run viewer: [dev log](dev-log/2026-12-20-phase-2-run-viewer.md)
- Local setup without Docker: [dev log](dev-log/2026-12-30-phase-2-local-setup.md)
- Language models: [dev log](dev-log/2026-12-30-phase-2-llm-gateways.md)
- Target architecture: [document](architecture.md), [dev log](dev-log/2026-12-30-phase-2-target-architecture.md)
- Morning sweep, step 1, jobs, claims and caps: [dev log](dev-log/2026-12-30-phase-2-claims-and-caps.md)
- Morning sweep, step 2, scoring and screening answers: [dev log](dev-log/2026-12-30-phase-2-scoring-and-answers.md)
- Morning sweep, step 3, browser and Naukri search: [dev log](dev-log/2026-12-30-phase-2-naukri-search.md)
- Morning sweep, step 4a, new pages, ticks and a faster search: [dev log](dev-log/2026-12-30-phase-2-today-page.md)
- Morning sweep, step 4b, applying on Naukri: [dev log](dev-log/2026-12-30-phase-2-applying.md)
- Morning sweep, step 5, export and tracker copy: [dev log](dev-log/2026-12-31-phase-2-export-and-tracker-copy.md)
- The complete build, all five phases, dashboard and Windows program: [dev log](dev-log/2026-12-31-phase-2-complete-build.md), [final report](final-report.md)

## Next

1. The first live runs, one portal at a time: see "needs live tuning" in [portals.md](portals.md).
2. The questions in the chat of Naukri.

## Agreed decisions

- **Every step tells its story** with short, simple sentences through `Progress` and `RunEvents`; technical data goes into the details.
- **Only the gateway talks to a model**, and every call is stored.
- **The viewer pages lead to the Google login and back.** API calls still get a 401.
- **Screenshots only from practice runs**, because the repository is public.

The decisions and open issues of [Phase 1](phase-1-progress.md) still apply.
