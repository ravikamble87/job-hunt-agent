# Dev log: Phase 2 — run viewer

**Date:** 2026-12-20
**Outcome:** the daily run can be watched live on one simple page. Every event is stored, so a reload or a late start shows the whole story. The steps are still placeholders with invented data. `./mvnw -B verify` passes (222 tests).

## What was set up

- **V4**: table `run_event` and the counter `daily_run.last_event_seq`.
- **`RunEvents`**: steps call `context.say(...)`, `detail(...)`, `toolCall(...)` and `check(...)`. The orchestrator adds the start and end of the run and its steps, and every problem.
- **`GET /api/runs/{id}/events`** as JSON, and **`/events/stream`** as Server-Sent Events. Both take `?after=<seq>`; the stream also takes `Last-Event-ID`.
- **`GET /api/steps`**: friendly names and explanations, which are kept only in `DailyStep`.
- **`/run.html`**: the page, in plain HTML, CSS and JavaScript. **`/run/today`** redirects to it.
- **`run-daily.ps1`** opens the viewer unless `-NoBrowser` is passed.
- Placeholder steps tell a made-up story, with a pause of one second between sentences (`app.run.placeholder-pause`).

## How an event reaches the page

1. One SQL statement checks that the attempt owns the run, raises the counter and inserts the event.
2. After the commit, the open streams of that run are woken up.
3. Each stream reads everything after the last number it sent, and sends it.

The wake-up carries no data. Replay and live events take the same path, so nothing can be lost or sent twice between them.

## Where the LLM hook goes

The LLM gateway will be the only class with a Spring AI client. Steps call it with their `StepContext`. Around each model call it uses `context.events().prompt(...)` and `modelReply(...)`, and writes the ledger row in the same place. A step therefore needs no event code and cannot forget it. `DailyRunOrchestratorTest` proves this with a fake gateway.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | The step states had no colour | `#steps .state` is more specific than `.done .state` | The state rules also start with `#steps` |
| 2 | The newest sentence was below the visible part of the page on a laptop | The timeline had a fixed share of the window, whatever was above it | The page is as high as the window, and the timeline takes what is left |

## Decisions

- **A counter in `daily_run` instead of `max(seq) + 1`.** Raising it locks the row until the commit, so events become visible in the order of their numbers. With an identity column, number 8 could be committed before number 7, and a reader that has seen 8 would never ask for 7.
- **The unique constraint `(run_id, seq)` is also the index** for reading; a second one would be a duplicate.
- **A change of status and its event share a transaction**, so the page and the tables never disagree.
- **A step's own sentences are stored in a separate transaction**: they show at once and survive a rollback in the step. If storing one fails, it is logged and the step goes on.
- **The gateway gets the context as a parameter**, not from a thread-local, which would be lost when a step uses more threads.
- **Streams end after 30 minutes.** The browser reconnects by itself, and the login is checked again.
- **Streams are closed as soon as the app starts to stop**, because the web server would otherwise wait for them.
- **The viewer pages lead to the login and back.** Only these are remembered; remembering API calls would create a session for each rejected one.
- **NUL characters are replaced**, because PostgreSQL cannot store them and emails can contain them.

## Known limitations

- Runs from before V4 have no events; the page says so.
- The wake-up works within one app instance. With several, it needs `LISTEN/NOTIFY` or Redis.
- From Phase 2 on, events will contain real email text and prompts. They stay in the local database behind the login. Take screenshots only from practice runs.

## Next

The LLM gateway, then the first real step.
