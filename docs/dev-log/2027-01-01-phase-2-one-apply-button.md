# Dev log: Phase 2 — one clear button to apply

**Date:** 2027-01-01
**Outcome:** if it is not clear which button applies, the job is left to the user and nothing is reserved. Applying on Hirist itself is still not proven.

## Issue and fix

| Issue | Root cause | Fix |
| --- | --- | --- |
| An application on Hirist was "not sure", although most likely nothing was clicked | `prepare` was content with any number of buttons, hidden ones too. `clickButton` wants exactly one that can be seen, and looked only after the job was reserved | `prepare` counts the visible buttons with `ApplyTab.visibleButtons`. If there is not exactly one, it keeps the page and leaves the job to the user |

## Decisions

- **The check is before the claim, not a weaker rule after it.** After the claim every error stays `UNCONFIRMED`. That rule prevents applying twice and did not change.
- **The browser counts, not the HTML.** Whether a button can be seen depends on styles that the text of the page does not show.
- **With several buttons the app does not take the first.** It could belong to another job on the page.

## Known limitations

- The page of that evening was not kept, so it is unknown what the buttons on Hirist look like. The next kept page will show it.
- The claim of that application stays as it is. The user has to look on Hirist.
