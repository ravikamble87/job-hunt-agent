# Decisions and assumptions

Choices made while building, where the specification left room. Larger ones are in the [decision records](adr/).

## Settings and private folder

1. **All keys are below `jobhunt:`**, in camelCase. The prefix keeps them apart from Spring's own settings, and makes a mistyped key an error.
2. **Four values have no default** and are required: `applicationEmail`, the Google client id and secret, the run token and the database password. They are personal or secret, and the repository is public.
3. **The default file names are neutral** (`Job_Search_Tracker.xlsx`, `resume.pdf`). The real names are only in the private settings.
4. **Files of the earlier layout stay where they are** (`private/settings.yaml`, `private/chrome-profile` and others). Everything was copied. They can be deleted by hand once the app works.
5. **The browser profile was copied too**, so that existing sign-ins need not be repeated.
6. **LinkedIn is enabled in the example**, because its phases are part of the specification. LinkedIn forbids automation; one word in `portals.yaml` turns it off.

## Database

7. **Tables that exist keep their names**; the [mapping](tracker-mapping.md#where-the-names-of-the-specification-are) lists them.
8. **A job has no status column.** Its state follows from the claim, the decision of the user and the reason why it was left to them. A second copy of the same fact could contradict the first.
9. **One contact per job is a unique constraint** on `action_job`, not a check in Java. A second message about the same job is impossible, also from two threads.
10. **A trigger refuses to delete contacts and actions.** Archiving is a date, so the duplicate checks still see the row.
11. **`SENDING` is an extra action status**, between the click and its result. Whatever is still `SENDING` when the app starts was cut off, and is never sent again by itself.
12. **The vector extension** was already removed from `V1` (ADR 0007).

## Models and verification

13. **The cost limit counts Claude's estimates**, although the subscription is already paid. It is the careful reading: at the limit Claude stops, and the models on this machine go on. Raise `cost.monthlyLimitInr` if that is too strict.
14. **A call is booked with the most it can cost** and corrected afterwards. So parallel calls cannot exceed the limit together.
15. **Free first also for drafts.** The local model writes them, the verifier checks them, and a model with less than 70 % accepted work (after 10 checks) moves behind the others for that kind of task.
16. **Without `llama3.1:8b` the verifier falls back** to any other model that did not write the text. If there is none, the rules decide alone and the verdict says so (`RULES_ONLY`).
17. **Scores that only the rules gave are not sent to a model.** The rules are the check there.
18. **"Paid service"** means a gateway that costs money per call. There is none yet; the guard and the approval exist and are tested.

## The daily run

19. **Phase 5 has reserved time.** The others end early enough that the export always happens, even if they use up everything.
20. **A trigger during the day repeats only phases with gaps**, and always phase 5. At logon, a day that already has a run is left alone.
21. **After a restart, an unfinished run counts as failed at once** and can be resumed. Only one app can run at a time, because it takes the port first.
22. **All seen jobs are stored, not only the good ones.** The duplicate check needs them. Lists show the good ones first.
23. **"LinkedIn only ever sees one session" is a unique index**: one running agent per place. It also holds for work that is started by hand.

## Job portals

24. **Refreshing is uploading the same resume again.** It makes the profile fresh and changes no word in it. The headline is left alone. If the page already shows today's date, nothing is done.
25. **The pages of a portal are described in `portals.yaml`**, so a new portal needs no code. Naukri keeps its own classes.
26. **A decision about a job is an action.** The tick on the jobs page and "approve" on the actions page are the same row. Earlier ticks become proposals, because approved actions are also sent by the daily run.
27. **An approved application goes out at once with "Approve all", and otherwise with the next daily run.**
28. **BULK is applied one by one.** With one button for many jobs, nobody could tell which of them was sent.
29. **The general applier answers no questions.** If a portal asks something, the job is left to the user. Only Naukri's questions are answered from the file.
30. **Where applying means writing to a recruiter (Cutshort), the job is left to the user.**
