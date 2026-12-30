# Dev log: Phase 2 — jobs, claims and daily caps

**Date:** 2026-12-30
**Outcome:** the database makes sure that no job is applied to twice and no daily cap is exceeded, also with several agents at once. Nothing searches or applies yet. `./mvnw -B verify` passes.

## What was set up

- **V6**: `job_posting` (one row per posting on a portal), `application_claim` (one row per job, whatever the portal) and `daily_counter`.
- **`JobFingerprint`**: company, title and city, without the ways in which portals write them differently.
- **`ApplicationClaims`**: an agent reserves a job before it clicks, then confirms it, marks it as unconfirmed, or releases it.
- **`DailyCaps`**: the counters, per portal and in total.

## How a reservation works

In one transaction:

1. Insert the claim. If the fingerprint is taken, stop and say where and when.
2. Raise the counter of the portal, only while it is below the cap.
3. Raise the total in the same way.

If a counter is full, everything is rolled back, so the job stays free. All agents lock in this order, so they can wait for each other but never deadlock.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | "Bengaluru East", "Multiple locations" and "A & B" counted as cities, and a department in brackets as part of the company | The rules had only been tried on made-up postings | Tried them on about 300 real ones, outside the repository, and added these cases with invented names |

## Decisions

- **The guarantee is a unique constraint**, not Java code: it also holds after a crash and between two programs.
- **After an unclear result a job is never tried again by itself.** Missing one application is better than sending two. The same goes for a claim that is still reserved when the app starts.
- **When in doubt, two postings are the same job.** Large companies sometimes post two openings with the same title in the same city; the second is then skipped.
- **"Lead", "principal" and "architect" stay in the fingerprint**, unlike "senior": they are different jobs.
- **The fingerprint is readable text**, not a hash, so a wrong match can be understood by looking at it.
- **Applications by the user or from earlier use no place.** The caps limit the agent.

## Known limitations

- For a job in several cities only the first counts. Two portals that list them in a different order look like two jobs.
- Different spellings of a company, such as "JPX" and "J P X", are not matched.

## Next

Scoring and screening answers.
