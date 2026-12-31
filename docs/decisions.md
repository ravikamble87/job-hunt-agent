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
