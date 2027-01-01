# Dev log: Phase 2 — the date on Instahyre

**Date:** 2027-01-01
**Outcome:** the app recognises a resume that Instahyre accepted on the first nine days of a month. Seen on the kept page; the next run has to confirm it.

## Issue and fix

| Issue | Root cause | Fix |
| --- | --- | --- |
| The resume was uploaded twice and the refresh still stopped with "the page does not say so" | The page says "Last updated on Jan 01, 2027", but the settings only knew "Jan 1, 2027" | `portals.yaml` has the form `{MMM dd, yyyy}` too, with a test for the first day of a month |

## Decisions

- **The fix is in the settings, not in the code.** How a site writes its dates belongs to the site, and `ResumeRefreshAgent` already tries every form in the list.
- **The form without the zero stays.** From the 10th on both are the same, and a wrong match is not possible: each form contains the full date of today.
- **The test reads the real `portals.yaml`**, because the mistake was there.

Anyone with a `portals.yaml` of their own has to add the form there too.
