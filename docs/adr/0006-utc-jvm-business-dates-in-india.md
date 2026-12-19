# ADR 0006: Run the JVM in UTC, count business dates in Asia/Kolkata

**Status:** Accepted
**Date:** 2026-12-19 (written after the fact; in use since 2026-12-09)

## Context

- On Windows in India, the JVM reports the old zone id `Asia/Calcutta`, which the PostgreSQL image rejects, so the app could not start.
- The app runs on a Windows laptop, in Linux containers, in CI and later on AWS, each with its own default zone.
- "Once a day" and "due today" mean a calendar day in India. Until 05:30 IST, the date in UTC is still the day before.

## Decision

- Every JVM runs with `-Duser.timezone=UTC`, and instants are stored as `timestamptz`.
- Business dates are computed from an injected `Clock` in the zone `Asia/Kolkata`, in one place: `BusinessTime`.
- Times are converted to IST only for display.

## Alternatives considered

- **Run everything in `Asia/Kolkata`:** business dates would come for free, but the code would silently depend on a setting of each machine.
- **UTC dates everywhere:** simple, but a run at 04:00 IST would count for the previous day.

## Consequences

- The app behaves the same on every machine, and tests can set any moment with a fixed clock.
- `LocalDate.now()` without a clock or zone is a bug in this codebase.
- IDE run configurations have to set the flag themselves; Surefire and the Dockerfile already do.

## When to revisit

If the app gets users in other time zones. The zone would then belong to the user.
