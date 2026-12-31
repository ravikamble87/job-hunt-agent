# Dev log: Phase 2 — export and tracker copy

**Date:** 2026-12-31
**Outcome:** the list on the Jobs page can be saved as Excel, CSV or JSON, and the app keeps a daily copy of the tracker with all jobs in it. The original tracker is only read. All tests pass.

## What was set up

- **`JobExportController`** and the button "Export this list": the file has exactly the jobs that the page shows.
- **`JobFileWriter`**: one list of columns for all three formats. A column that is marked private is left out of a list that is safe to share.
- **`TrackerCopy`**: the tabs of the tracker as they are, plus "Jobs" and "Applications". Written after each search and each round of applying, and with a button on the page "Tools".

## Decisions

- **The page sends the ids of its jobs.** Its filters are in the browser. Repeating them on the server would be a second version of the same rules, and one day the file would differ from the page.
- **"Safe to share" is on unless switched off.** It leaves out the choices of the user, the reasons for the points (they show the profile) and the notes. The name of a full list says "private".
- **One copy per day, not per run.** Two or more runs a day would push out the older days quickly; so the last 14 copies are 14 days.
- **The tracker is read into memory first.** The Excel library never gets a file that it could save into.
- **The copy is written under another name and then renamed.** After a crash there is the old copy or the new one, but never half of one.
- **A copy that fails does not change the result of the run.** The story of the run says why. After a failed run there is no copy, because the app may just be closing; the next run or the button makes it.
- **A Java lock, not the database, for the file.** Rules about data still come from the database. This is one file, written by one process.
- **Text that looks like a formula stays text**, because titles and companies come from websites. Excel gets text cells; CSV has no types, so it gets an apostrophe in front.

## Checked

- With the real tracker: every cell of the old tabs has the same content, type and format in the copy, and the original has the same checksum and date.
- The page in Chrome with invented jobs. The button asks for the jobs shown and uses the name that the app gives the file.

## Known limitations

- Changes in a copy are not read back, and the file of the same day is replaced.
- Applications from before the app have no stored posting. Their company and title are the plain words used for comparing, so the words of a title are in alphabetical order.
- A tracker with charts or pictures was not tried; the current one has none.

## Next

Finding the right person to write to, for Naukri jobs first.
