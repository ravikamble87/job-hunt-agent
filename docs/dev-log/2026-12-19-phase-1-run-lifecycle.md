# Dev log: Phase 1, Task 3 — run lifecycle

**Date:** 2026-12-19
**Outcome:** a triggered run executes its eight steps in the background and ends as `SUCCEEDED`, `PARTIAL` or `FAILED`; an unfinished day can be resumed with a `MANUAL` trigger; `./mvnw -B verify` passes (117 tests).

## What was set up

- `DailyStep` (domain): the eight steps of Accelerator 0, and which of them `ACTIVE_ONLY` runs (1-3, 7-8).
- `Step`, `StepContext`, `StepResult`: what Phase 2 implements. A real step replaces its placeholder bean in `PlaceholderStepsConfig`.
- `DailyRunOrchestrator`: runs the steps on virtual threads and records a `run_step` row for each.
- `V3__run_deadline_and_step_error.sql`: `daily_run.deadline_at`, `run_step.error_message` and `run_step.attempt`.
- `RunTrigger` resumes unfinished runs; new contract tests cover it. The response has a new `resumed` field.

## Rules

- **A failed step stops the run.** The run becomes `FAILED` with a message such as `Step 2 (Status check) failed: <reason>`.
- **A step can report a gap** (e.g. a source that is not reachable). The run continues and ends as `PARTIAL`.
- **A run has 30 minutes** (`app.run.max-duration`). After that its step is interrupted and the run is `FAILED`. A resume gets the full time again.
- **Only `MANUAL` resumes** a run of today that is `FAILED`, `PARTIAL`, or still `RUNNING` after its deadline. Steps that succeeded are not repeated. The run keeps its original mode.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | The existing contract test `sameDayRepeatIsSkippedWithTheSameId` failed | It repeated a `MANUAL` trigger after one hour; a run still `RUNNING` then is past its 30 minutes and may now be resumed | The test repeats after one minute; the case after the deadline has its own test |
| 2 | Later, on a documentation commit, CI failed in `stoppingTheApplicationFailsTheRun`: the run ended with an I/O error instead of "the application was stopped" | A race in the shutdown, not in the test. Stopping interrupted the step and also the thread that records the result. If the step ended first, that thread was already writing to the database, and an interrupt during network I/O closes the socket of a virtual thread | Only step threads are interrupted or cancelled; the recording thread may finish. The test now repeats 30 times (the old code failed 3 of 40 tests), and a new one covers a step that ignores the interrupt |
| 3 | CI failed again, in the new test for a step that ignores the interrupt: the run stayed `RUNNING` | A gap in fix 2. A step that started at the moment of stopping was not yet in the set of steps that `stop()` cancels | After adding a step to the set, the run thread checks again whether the app is stopping. Confirmed by widening the gap to 50 ms: the old code fails, the new code passes |

## Decisions

- **Resume is one `UPDATE` with the allowed states in its `WHERE` clause.** Of several concurrent callers only one matches, so the guarantee comes from the database, like the run lock itself.
- **The deadline is stored and identifies the attempt.** Every write checks it. If a laptop sleeps through the limit and the run is resumed elsewhere, the old attempt can no longer write.
- **Each step runs on its own virtual thread**, because only another thread can stop waiting for it. Java cannot kill a thread: a step that ignores the interrupt keeps running, but its result is discarded.
- **Steps read earlier outputs from the stored JSON**, never from memory, so a resumed run behaves like an uninterrupted one.
- **Stopping the app fails the running step** with the reason "the application was stopped". After a crash, the run is closed at the next start once its deadline has passed.

## Known limitations

- After a crash, the run cannot be resumed until its 30 minutes are over.
- If a `PARTIAL` step is repeated, later steps that succeeded are not, even if they used its output. This matters once real steps exist.

## Next

Task 4: one command to start a run.
