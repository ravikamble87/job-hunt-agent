# Dev log: Phase 2 — the Today page and a faster search

**Date:** 2026-12-30
**Outcome:** the app opens with a page that shows the stages of the day and what needs the user. Jobs can be ticked. The search waits less. Applying is still not built. `./mvnw -B verify` passes.

## What was set up

- **`index.html`, Today**: six stages to fold, with live progress and a button to stop. Stages that are not built say so.
- **`jobs.html`, Jobs**: a table with search, filters, ticks, and the reasons for the points at the side.
- **`tools.html`**: the former start page. **`app.js`** and **`app.css`** are shared, with a menu that folds.
- **V9**: what a search is doing right now, and what the user decided about a job.
- **`run-daily.ps1`** opens the Today page.

## Why the search was slow

The first real search took 21.5 minutes for 15 job pages: about 6 minutes of answers from the local model, and most of the rest pauses.

| Change | Effect | Risk of being blocked |
| --- | --- | --- |
| The model works during the pauses, on a second thread | About 6 minutes less | None, the portal sees the same |
| At most two jobs per company are opened | Fewer pages when a company posts one job many times | Lower |

The pauses stay as they are. Both numbers are estimates until the next real search.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | `-Stop` said that no app was running, although it was | The app was started as administrator; Windows hides the command line of such programs from others | The script says so, and keeps the file with the process id |

## Decisions

- **One scoring thread per search, not many.** The local model answers one question at a time anyway.
- **The rules score a job at once, the model corrects it later.** The page shows a result without waiting.
- **Stopping interrupts the thread of the search.** The model call is interrupted too. What was read so far stays.
- **The decision is a column of the job, not a claim.** A tick is a wish and can be taken back; a claim is the promise to apply once.
- **The page asks every three seconds** instead of using a stream. For one user this is simpler, and it recovers by itself after a restart of the app.
- **Parts of the page are drawn again only if their data changed**, otherwise the keyboard focus would be lost every three seconds.

## Known limitations

- The time left is a guess from the average pause.
- Ticks have no effect yet.
- The run viewer keeps its own look.

## Next

Applying to the ticked jobs, then export and the tracker copy.
