# Dev log: Phase 2 — applying on Naukri

**Date:** 2026-12-30
**Outcome:** the app applies to ticked jobs on Naukri. The first real application was sent the same evening, started and watched by the user. `./mvnw -B verify` passes.

## What was set up

- **`PortalApply`**: takes the ticked jobs with enough points, best first, one at a time, within the daily limits and with the usual pauses.
- **`PortalApplier`** with `NaukriApplier`: the pages of one portal, in two steps, `prepare` and `submit`.
- **`ApplyTab`**: a tab that can click and type. Searching gets a `PortalTab`, which cannot.
- **`AppliedElsewhere`**: reads the lists of other tools that apply, and claims those jobs.
- **`scripts/sign-in.ps1`**: a normal Chrome window with the profile of the app, to sign in once.
- **V10**, and on the pages: stage 4, the list of jobs that wait for the user, "I applied" and "It was not sent".

## How one application works

1. The page of the job is opened. Not signed in: stop. Applied already: remember it. Only on the company site: left to the user.
2. The job and one place of the daily limits are claimed in one transaction.
3. The click on "Apply". Questions are answered one by one, only from the answer file.
4. A question without an answer: the chat is left, and the page is opened again. If it still offers to apply, nothing was sent; the job is left to the user with the question, and the claim is given back.
5. A confirmation on the page: applied. Anything else: not sure. The claim stays, the portal stops, and the user is asked to look.

## Decisions

- **Two steps with the claim between them.** An error before the claim has certainly sent nothing, an error after it may have. So one rule is enough for all errors, also for those nobody thought of.
- **Reading and clicking are different types.** The compiler, not a review, makes sure that a search cannot click.
- **Stopping never cuts off an application.** It is a latch that is looked at between two jobs, not an interrupt.
- **Unreadable lists of earlier applications stop everything.** Reading them as empty would risk applying twice.
- **Words that were on the page before the click are no confirmation.**
- **Only an element that is there exactly once, and visible, is clicked.**

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | Naukri answered "Access Denied" to a look at a job page during development | The look used a Chrome without a window | Accepted, not worked around. The app itself uses a visible window |
| 2 | A job that another tool had applied to was still offered | The lists name the same cities in another order, and only the first one counts for the comparison | The id of the posting in the link is compared as well |
| 3 | The first live try found no button to apply, although there was one | With a sign-in there are two buttons with the same id, the second in a bar for scrolling, and only a single match is clicked | Only the button in the header of the job counts. The page is now kept also before the click, and the portal stops instead of opening the next job |
| 4 | The first application was only recognized by opening the job again | The confirmation page has other words than expected: `Applied to "<title>"` | The page was kept, and its element is recognized now |

## Known limitations

- The chat with questions is built from general knowledge, not from the live page. If it looks different, the result is "not sure" and not a wrong answer. The page is then kept in the profile folder as `page-not-understood.html`.
- Whether leaving the chat always sends nothing is an assumption. The check in step 4 is there for that.
- `apply.mode: AUTO` does not apply by itself yet; only the button starts it.
- With one portal there is no choice between routes yet.

## Next

Export and the tracker copy.
