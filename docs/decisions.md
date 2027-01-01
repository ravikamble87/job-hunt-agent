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
    A score is the exception: only the rules check it (2027-01-01).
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

## LinkedIn and target companies

31. **A hiring post becomes a job** with the source LINKEDIN_POST, so that scoring, the duplicate check and the export treat all jobs alike. Without a named company it is stored as "Posted by <author>".
32. **Rules read most posts, a model the rest.** An e-mail address or link in a post is copied by a rule, never by a model.
33. **AI Accelerator 0 is run only as a search for companies.** Its other steps need a mailbox, files or LinkedIn, which that model does not get. The accelerators it names are sent along. Every company needs a source on the web.
34. **At most `maxCompaniesPerRun` companies per day are looked up on LinkedIn**, each at most once a week.
35. **People are also looked for where a good job has no contact yet**, wherever the job was found.
36. **How a person is reached:** a message if they are connected, else an e-mail to an address that was seen, else an invitation. A guessed address is never used.
37. **If a company has more jobs than contacts, but more than one contact, each contact gets one job** and the other jobs wait. The combined message is only for the single contact.
38. **Without an AI there is a standard text**, marked as such, so that the user can edit it.
39. **LinkedIn's Easy Apply is not automated.** These jobs are left to the user.

## Sending, closing and the export

40. **An approval starts sending.** With `outreach.sendAutomatically: false` it waits for the button "Send now". What had to wait (limit, office hours, Gmail) is tried again every ten minutes.
41. **The send window is for messages to people.** Applications go to a website, so they are sent at any time.
42. **"Approve all" approves the rows on the screen.** A row that was added meanwhile is not approved, because nobody has seen it.
43. **A message that may have gone out counts as sent** and is never repeated. Its row says that the app is not sure.
44. **After a warning page the sender stays away from LinkedIn for that day**, until the user presses "Send now".
45. **LinkedIn belongs to the daily run while it is going on**; messages there wait until it is over.
46. **The signature is fetched from Gmail and added by the app.** Gmail adds it only to mails written on its own pages, not to mails sent by a program.
47. **Replies are looked for only in the conversations of the app, once a day.** Words such as "unfortunately" count as a no. That can be wrong, but then only nobody is written to. Replies on LinkedIn are entered by the user.
48. **The export has exactly the sheets of the tracker.** The extra sheets of the earlier copy (jobs, applications) are gone; applications are in "Next Steps", and the Jobs page has its own export. Rows the user already has are not added again.
49. **The export is checked after it was written:** if anything of the tracker is missing in it, it is thrown away.
50. **Jobs that no portal has shown for `closeAfterNoReplyDays` days are archived too**, unless something about them is still open.

## Dashboard and Windows program

51. **An edited draft is saved when it is approved.** What is on the screen is what goes out, also without "Save my text".
52. **The defaults on the Settings page come from the settings records**, filled with nothing. Sections with secrets (`login`, `database`) are left out completely; the key of Gemini is shown as "set" or "not set".
53. **`tools.html` is gone.** Its buttons for the tracker are on the Settings page.
54. **The Windows program is the same jar** with the profile `desktop`: icon next to the clock, log file, a message if it cannot start. The core knows nothing about it.
55. **It is installed per user**, with shortcuts in the start menu and the Startup folder. The working directory of the shortcuts is the repository, because `private` is there.
56. **At logon the app waits up to a minute for PostgreSQL**, starts the run of the day and shows no window. A run that already exists is left alone; the button on the Today page goes on with an unfinished one.
57. **The install scripts never end the running app by force**, because it may be sending something. They ask the user to choose Quit.
58. **Starting the program a second time only opens the window.**
