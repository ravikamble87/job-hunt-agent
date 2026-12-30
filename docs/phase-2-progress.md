# Phase 2 progress

## Done

- Run viewer: [dev log](dev-log/2026-12-20-phase-2-run-viewer.md)
- Local setup without Docker: [dev log](dev-log/2026-12-30-phase-2-local-setup.md)
- Language models: [dev log](dev-log/2026-12-30-phase-2-llm-gateways.md)

## Next

1. `docs/architecture.md` and the ADRs for "approve, then act" and "PostgreSQL is the record".
2. The morning sweep, Naukri first.

## Agreed decisions

- **Every step tells its story** with short, simple sentences through `StepContext`; technical data goes into the details.
- **Only the gateway talks to a model**, and it takes the `StepContext` as a parameter.
- **The viewer pages lead to the Google login and back.** API calls still get a 401.
- **Screenshots only from practice runs**, because the repository is public.

The decisions and open issues of [Phase 1](phase-1-progress.md) still apply.
