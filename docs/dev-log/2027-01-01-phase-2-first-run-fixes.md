# Dev log: Phase 2 — what the first run of the complete app showed

**Date:** 2027-01-01
**Outcome:** four problems from the records of the first run are fixed. The portals themselves were not reached in that run, so they still need live tuning.

## Issues and fixes

| Issue | Root cause | Fix |
| --- | --- | --- |
| A Chrome window that was still open gave the same sentence once per portal | Every agent tried to open the browser itself | `PortalsPhase` opens the window first. If that fails there is one message, and no agent starts |
| A job that the app had applied to was waiting for approval again | V15 turned old ticks into actions without looking at `application_claim` | `ApplyActions.settleApplied()` closes such actions at the start of the portal phase |
| A long research result was "checked" although the second model saw only its beginning | The verifier cut the text at 6000 characters without saying so | All of it is sent, up to 20,000 characters. Longer texts get `RULES_ONLY`, not `PASSED` |
| "I wrote 0 messages" did not say why | The reason was never asked for | `OutreachPlanner.whyNone()` says it, and the phase adds when LinkedIn is switched off |

## Decisions

- **An empty tab holds the window during the whole phase.** The browser closes with its last tab, so a check that opens and closes would make Chrome start twice. It needs no new method in `PortalBrowser`.
- **No migration for the old actions.** The same gap opens whenever an application becomes known after its job was proposed, for example from the applied lists. A repair that runs every day covers both.
- **Only confirmed applications are settled.** `UNCONFIRMED` stays for the user to check, and a rejected job stays rejected.
- **`sent_at` is the day of the application**, not of the repair, so that archiving counts from the right day.
- **Too long means no opinion, not half an opinion.** 20,000 characters are roughly 5,500 tokens of English, which leaves room in the 8,192 that the local models are given.

## Next

A run with the sign-in window closed, to see what the portals themselves say.
