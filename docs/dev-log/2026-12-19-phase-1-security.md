# Dev log: Phase 1, Task 6 — security

**Date:** 2026-12-19
**Outcome:** the app needs a Google sign-in with one allowed account; the run command uses a token that can only trigger runs; health stays public. `./mvnw -B verify` passes (169 tests).

## What was set up

- `app/security`: two filter chains, the check for `ALLOWED_EMAIL`, and the filter for `RUN_TRIGGER_TOKEN`.
- New settings: `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `ALLOWED_EMAIL`, `RUN_TRIGGER_TOKEN` (at least 32 characters). The app does not start without them.
- A small start page at `/` with buttons for the run, the import and the main lists. It was not in the plan: without it there would be nothing to see after signing in, and no way to start an import.
- Tests and CI use dummy values and never contact Google.

| Call | Without login | Signed in | With the run token |
| --- | --- | --- | --- |
| `GET /actuator/health` | 200 | 200 | 200 |
| `GET /` | redirect to Google | start page | redirect to Google |
| `POST /api/runs/trigger` | 401 | allowed with CSRF token | allowed |
| everything else | 401 | allowed (writes need the CSRF token) | 401 |

Checked against Google with the real client: it accepts the client and the redirect URI and shows its sign-in page.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | A test for the CSRF cookie failed, but passed when run alone | The `csrf()` test helper replaces the token storage inside the shared filter chain, also for the embedded server of the same test context | Real-HTTP tests have their own class and context, without `csrf()` |
| 2 | A write without login returned 403 instead of 401 | The CSRF check runs before the login check | The access-denied handler answers 401 when nobody is signed in |
| 3 | Every rejected call created a session | Spring Security remembers the requested page for after the login | Request cache disabled; the login always leads to the start page |

## Decisions

- **The email must match and be verified by Google.** An unverified address proves nothing.
- **The token has its own stateless chain**, which matches only the trigger endpoint and only when the header is present. It cannot open anything else or turn into a login.
- **The token is compared in constant time**, so response times do not reveal how much of a guess was right.
- **The token chain has no CSRF check**, because a browser never adds that header by itself. The browser chain keeps the check.
- **Only `/` redirects to the login.** API calls get a plain 401, which programs can handle.
- **Errors are rendered without a login check**; otherwise a 400 would turn into a 401.
- **Only `openid`, `profile` and `email` are requested.** The login gives no access to Gmail or Calendar.

## Known limitations

- Sessions are kept in memory, so a restart signs the user out.
- Use `http://localhost:8080`, not `127.0.0.1`: Google only accepts the registered redirect URI.

## Next

Task 7: docs and Phase 1 close-out.
