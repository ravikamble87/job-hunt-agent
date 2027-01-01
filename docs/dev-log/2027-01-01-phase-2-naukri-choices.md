# Dev log: Phase 2 — choices in the chat of Naukri

**Date:** 2027-01-01
**Outcome:** the app understands the first question with choices that was seen live. Built from the kept page; a real application has to confirm it.

## Issues and fixes

| Issue | Root cause | Fix |
| --- | --- | --- |
| "It asks something in a way that I do not understand" at a question with eight choices | The chat always contains a text box and a file field. The app took them for two more things to fill in | A text box inside `d-none` and the field `chatbot_Uploader` do not count |
| "Available now" would not have matched an immediate notice period | Only the word "Immediate" was known | `ScreeningAnswers` knows both |

## Decisions

- **Only a hidden text box is ignored.** If choices and a visible text box are there together, the job is still left to the user.
- **The same choices twice in a row are not answered.** They may be left over from the last question. The app waits for other ones, then keeps the page and leaves the job to the user.
- **This needs a question mark at the end.** After the last answer the chat may say "Thank you" while the old choices are still there. The application may be sent then, so the result is "not sure" and it is never tried again.

## Known limitations

- Two real yes-or-no questions in a row are left to the user as well. A kept page of such a case will show how new choices can be told from old ones.
