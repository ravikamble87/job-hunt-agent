# Dev log: Phase 2 — one search on Indeed

**Date:** 2027-01-01
**Outcome:** Indeed is searched once a day. Whether it then lets the app open jobs is not known yet; the next run will show it.

## Issue and change

| Issue | Root cause | Change |
| --- | --- | --- |
| Indeed jobs were found, but never opened | The site refused the second search with 403 in both runs that evening, and after a refusal the app opens no page | `searchQueries: [Java Technical Lead]` for Indeed in `portals.yaml` |

## Decisions

- **Fewer visits, no way around the refusal.** The app still stops at the first 403.
- **A setting, not a rule in the code.** How much a site accepts belongs to the site.

## Known limitations

- Jobs that only a search for "Java Architect" shows are missed on Indeed.
- If opening a job is refused too, Indeed can be switched off with `enabled: false`.

Anyone with a `portals.yaml` of their own has to change the entry there too.
