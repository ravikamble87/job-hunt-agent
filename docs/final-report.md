# Final report: the complete build

**Date:** 2026-12-31. Assumptions made on the way: [decisions.md](decisions.md). How it works: [architecture.md](architecture.md).

## What was built

- **The daily run** with five independent phases, time limits, and the portals side by side while LinkedIn sees one slow visitor.
- **Job portals:** refresh, search, points, one action per job across portals, applying within limits.
- **LinkedIn:** hiring posts, jobs and people at target companies, connection notes and messages.
- **Target companies** from AI Accelerator 0, through Claude with web search.
- **Contacts & Actions:** edit, approve, reject, "Approve all"; sending through Gmail and LinkedIn within daily limits and office hours.
- **Tidying up:** replies, archive instead of deleting, a daily Excel file in the form of the tracker.
- **Models:** free ones first, a second model that checks the first, a ledger, and a hard monthly limit.
- **Dashboard** with eight pages, and a **Windows program** with an icon next to the clock.

## Tests

687 tests on the laptop: 686 passed, 1 skipped (Gemini, which is switched off and has no key). They run against a real PostgreSQL. No test visits a real website, Gmail or LinkedIn; the smoke tests of the models ask the local programs if they are there.

- `FullDayTest` plays two days with the whole app: nothing goes out before the approval, the job that is on two portals is applied to once, and nothing is repeated on the second day.
- `DashboardPagesTest` opens every page in a real Chrome.
- The export was tried once with the real tracker: all six sheets were filled, and the original did not change.
- The Windows program was built, installed into a test folder, started and removed again, with invented settings.

## Not yet proven

**Needs live tuning** means: it works with invented pages, but nobody has seen it work on the real site. Real pages differ, so expect some agents to stop with a sentence that says what they did not understand. [How to repair it](portals.md).

| Part | State |
| --- | --- |
| Naukri: search, apply | Seen live. The questions in its chat need live tuning |
| Naukri, Hirist, Instahyre, Wellfound: refresh | Needs live tuning |
| All other portals: search | Needs live tuning |
| Hirist: apply | Needs live tuning |
| Other portals: apply | Left to you, under "to apply yourself" |
| Foundit, Indeed, Cutshort, Weekday, iimjobs: refresh | Not built; the reasons that are known are in [portals.md](portals.md) |
| LinkedIn: reading and sending | Needs live tuning |
| Gmail: sending and replies | Needs live tuning |
| Icon next to the clock: its menu | Not clicked in a test |

Also not there: an `.exe` installer (WiX is not installed), and search over past documents.

## Good to know

- **LinkedIn and some portals forbid automation and may restrict an account.** The pauses and limits lower the risk; they do not remove it. `enabled: false` in `portals.yaml` switches a site off.
- **Two refreshes:** if other scheduled tasks refresh the same profiles, only one of the two is needed. Where a page shows today's date, the app sees that and leaves the profile alone.
- **Without `llama3.1:8b`** the second check of the local model falls to Claude, or only the rules check.

## Manual checklist

1. Database, in PowerShell as administrator, if not done before: `powershell -ExecutionPolicy Bypass -File .\scripts\setup-postgres.ps1`
2. `private\config\secrets.yaml`: Google client id and secret, run token. In the Google Cloud console: add the redirect address `http://localhost:8080/api/gmail/callback`, turn on the Gmail API, add the scopes `gmail.send` and `gmail.readonly`, and publish the app.
3. Models: `ollama pull qwen2.5:7b` and `ollama pull llama3.1:8b`
4. Sign in to Gmail, the portals and LinkedIn: `powershell -ExecutionPolicy Bypass -File .\scripts\sign-in.ps1`
5. Install: `powershell -ExecutionPolicy Bypass -File .\scripts\install-windows.ps1`
6. Start "Job Hunt Agent" from the start menu. On the Settings page: "Import my companies", then "Connect Gmail".
7. Log off and on. The icon appears next to the clock and the run of the day starts.
