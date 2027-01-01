# Dev log: Phase 2 — Weekday is searched by skill

**Date:** 2027-01-01
**Outcome:** the address, the links and one job page were checked in a browser without an account. The app itself has not searched there yet; the next run has to confirm it.

## Issues and fixes

| Issue | Root cause | Fix |
| --- | --- | --- |
| No jobs were recognised | The links look like `/company-title`, without `/job` in them | `jobLink` takes the links inside an `h3` that stay on the site |
| The jobs had nothing to do with Java | The site ignores `q` in the address, and its search box asks for an account | The address uses the public filter for skills, with `searchQueries: [Java]` |
| The location would have stayed empty | Weekday writes the city as `addressRegion` | `GeneralJobSearchAgent` reads it when `addressLocality` is missing |

## Decisions

- **No account and no way around the sign-up window.** The filter is open to every visitor.
- **Settings instead of a class of its own.** Only the location needed code, and that helps every general portal.
- **The test binds the real example settings**, because two of the three mistakes were there.

## Known limitations

- Only the first 20 quick-apply jobs are seen, not those under "All openings".
- The filter knows no seniority. The points sort out the junior jobs.

Anyone with a `portals.yaml` of their own has to change the entry there too.
