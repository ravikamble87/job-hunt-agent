# Dev log: Phase 2 — the browser and the Naukri search

**Date:** 2026-12-30
**Outcome:** the app looks for jobs on Naukri, reads the best-looking ones and gives them points. It cannot apply yet. Tried live with one search and four job pages. `./mvnw -B verify` passes.

## What was set up

- **`PortalBrowser`** with `ChromePortalBrowser`: the installed Chrome through Playwright, with a profile of its own in the private folder.
- **`PortalGate`**: recognizes captchas, sign-ins, one-time passwords and refusals. The portal then stops and says why; the others go on.
- **`PortalAgent`** with `NaukriAgent`: the addresses and pages of one portal.
- **`PortalSearch`**: what is the same for all portals: searching, storing, choosing, pausing, scoring.
- **V8**: `portal_run` with its journal, and what the page of a job says about applying.
- **`jobs.html`**: starts a search and shows the jobs with their points and reasons.

## How a search works

1. Each search text of the settings, jobs of the last three days, first page of results.
2. Every job gets points from the short text in the list.
3. The pages of the best ones are opened, at most `max-jobs-read`, with a random pause before each.
4. They get their points again, now from the full description. Jobs read before are not opened again.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | The live search stopped at the first job page, all tests were green | A selector without quotes: jsoup in the tests accepts it, Chrome does not | Quotes, and a test that runs the selectors of the agent in Chrome |
| 2 | The message of that problem was only "Error {" | Playwright writes the message on the second line | The message is taken from there, and the whole error goes to the log |
| 3 | A job about "login systems" would have counted as a sign-in page | The check looked for the word anywhere in the address | Only whole parts of the path count |

## Decisions

- **One thread for the browser.** Playwright allows only the thread that created it, and Chrome one process per profile. The pauses are outside of this thread, so portals hardly wait for each other.
- **A tab returns HTML and nothing else.** The agents only read text, so they can be tested without a browser, and there is no method with which one could click.
- **The check for captchas is in the browser class**, so that no agent can forget it.
- **No disguise.** Chrome runs as Playwright starts it, with a visible window. If a portal does not want that, the app stops.
- **No sign-in for searching.** Naukri shows everything needed without one, so the account is not involved.
- **Job data comes from the `JobPosting` block** that the page has for search engines. It changes far less than the layout.
- **Not inside the daily run**, which has a limit of 30 minutes. A unique index allows one running search per portal.

## Known limitations

- Jobs that are applied to on the company's site are recognized by a button that did not occur in the live try. If neither button is found, the page says nothing about it.
- The reasons of the local model are often vague, and it tends to give more points than the rules.
- Agencies often hide the company ("Leading Client"). Two such jobs with the same title and city count as one.
- Playwright brings its driver for all systems, which makes the jar much larger.
- In the container there is no Chrome, so the search works only on the laptop itself.

## Next

The page with tick boxes, then applying.
