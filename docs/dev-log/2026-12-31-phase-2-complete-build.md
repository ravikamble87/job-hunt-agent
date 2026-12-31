# Dev log: the complete build

**Date:** 2026-12-31
**Outcome:** see the milestones below. Assumptions are in [decisions.md](../decisions.md), the state before it in the [audit](2026-12-31-audit.md).

## M0: settings and private folder

- Three files in `private/config` instead of one; every key has a default. A test starts the app with the example and with only the required keys, and both must give the same settings. So the example can never show a default that is not true.
- Lists of records cannot have a `@DefaultValue`, so the scoring criteria get theirs in the constructor of the record.

## M1: database

- New tables for contacts, posts, actions and verdicts (`V12`), with the rules the user relies on as constraints: one contact per job, nothing deleted, no model that checks itself.
- `action_item` and `ProcessStage` were never used and are gone.

## M2: models

- `ModelRouter` decides which models to try, `LlmClient` asks them in that order, `OutputVerifier` checks the result, and `VerifiedWork` lets it be done again once.
- **Problem:** a contract test saw rows of other tests. **Cause:** Spring does not apply `@Transactional` of a subclass to the test methods it inherits. **Fix:** delete the rows explicitly.
- **Problem:** a test could not delete its folder right after Claude was stopped. **Cause:** the gateway ended the process but did not wait for it, and Windows keeps the folder locked until then. **Fix:** wait up to five seconds. The next real call uses the same folder, so this was not only a test problem.

## M3: the run engine

- Five phases replace the eight placeholder steps. `DailyRunOrchestrator` gives each a thread and a deadline; the portals run beside LinkedIn.
- **Platform threads, not virtual ones.** A phase is ended by an interrupt, and on a virtual thread an interrupt closes the database connection that is just being used.
- `portal_run` became `agent_run`: one journal for all agents. `AgentRunner` turns each way to end into a status and a sentence, so that no agent needs its own error handling.
- The pages get one message, "changed", over Server-Sent Events, and read their data again. Nothing can be missed or shown twice that way.
- **Problem:** the tests once hung for hours without starting. **Cause:** Maven looked up its remote repositories and got no answer. **Fix for local runs:** offline mode (`-o`) and a time limit.

## M4: the job portals

- `PortalsPhase` gives each portal a thread: refresh, search, propose, apply. A problem at one step or portal does not stop the rest.
- `GeneralJobSearchAgent`, `GeneralApplier` and `ResumeRefreshAgent` work from the settings alone. They read job pages through the `JobPosting` data, which portals keep stable for search engines.
- V15 moves decisions from `job_posting` to `action`. A unique index on the fingerprint makes "one application per job" hold across portals and threads, and a trigger writes the history.
- **Problem:** a button was not found in Chrome. **Cause:** Playwright hands a Java pattern to JavaScript, which does not know `\Q...\E`. **Fix:** the special characters are escaped one by one.
- **Stopping:** each worker is interrupted at most once, because a second interrupt could hit it while it stores how it ended, and the portal would stay "busy". An application that is being sent is never interrupted.

## M5: LinkedIn and target companies

- `LinkedInPages` holds every address and selector of LinkedIn, `LinkedInBrowser` every visit, with pauses of 45 to 120 seconds. All of it needs live tuning.
- One session at a time comes from the database: each LinkedIn agent runs at the place `linkedin`, and an index allows one running agent per place.
- After a warning page the phase does not visit LinkedIn again, but still writes drafts about what was saved.
- `OutreachPlanner.plan` is a pure function, so the one-contact rule is tested without a browser or a model. A unique constraint on `action_job` keeps it under parallel load.
- Drafts are checked by rules (length, numbers, forbidden claims, the role is named) and by a second model.

## M6: actions, sending, closing and the export

- `ActionBoard` holds every decision of the user. Each statement names the states it is allowed from, so a click cannot change a message that is just going out.
- `Outbox.take` uses a place of the daily limit and takes an approved message in one transaction. It is the only way to a message, so nothing unapproved can be sent.
- The senders know three results: sent, not sent for certain, unclear. Only "not sent" gives the place of the limit back.
- Gmail: the permission is separate from the login. The token is in `private/config/gmail-token.json`, and only the mailbox of the settings is accepted.
- `TrackerExporter` replaces `TrackerCopy`. It fills the tracker of the user as a form and finds columns by their headings.
- `action`, `contact` and `job_posting` rows are archived, never deleted.

## M7: dashboard and Windows program

- Eight pages with a left menu. They share `app.js`: `live` draws a page again after each "changed" event, `row` is a line that opens on a click, `checks` shows verdicts and questions to the models.
- `StatusController` has the banners and counts, `CheckController` what stands behind a row, `SettingsController` the settings in use.
- `DashboardPagesTest` opens every page in a real Chrome with invented answers. Every text in them is an attack (`<img onerror=...>`), so the test also proves that text from outside never runs.
- **Issue:** a draft that was edited but not saved would have gone out with the old text. **Fix:** approving saves first; a test covers it.
- **Issue:** arguments in the jpackage configuration are dropped as soon as a shortcut passes its own (`--logon`). **Fix:** the profile is a Java option, not an argument.
- Tried on the laptop with invented settings: build, install into a test folder, start with `--logon` (ready after 22 seconds), uninstall. The icon and its menu were not clicked.
- WiX is not installed, so there is no `.exe` installer.

## M8: two whole days, and the documents

- `FullDayTest` starts the whole app with two invented portals, an invented LinkedIn, models, mailbox and time. It is the only test in which all phases work on the same data.
- **Issue:** settings given by the test were mixed with the list of portals in the file. **Cause:** Spring merges lists from two sources entry by entry for unknown keys. **Fix:** the test writes a complete private folder, like a user has.
- README, architecture with a diagram of the day, ADRs 0012 to 0014, and the [final report](../final-report.md).

## First live run

- **Issue:** no portal could open Chrome. **Cause:** the window of `sign-in.ps1` was still open, and Chrome allows one window per profile. **Fix:** `run-daily.ps1` looks for that window before it builds or starts anything, and the message of the app says which window to close.
