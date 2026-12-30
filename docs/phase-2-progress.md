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

## Next

The morning sweep, Naukri first, in `APPROVE_FIRST` mode:

1. The first supervised application on Naukri.
2. Export and the tracker copy.

## Agreed decisions

- **Every step tells its story** with short, simple sentences through `StepContext`; technical data goes into the details.
- **Only the gateway talks to a model**, and it takes the `StepContext` as a parameter.
- **The viewer pages lead to the Google login and back.** API calls still get a 401.
- **Screenshots only from practice runs**, because the repository is public.

The decisions and open issues of [Phase 1](phase-1-progress.md) still apply.
