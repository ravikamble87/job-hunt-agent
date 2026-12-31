# The private folder

Copy this whole folder to `private` in the root of the repository and put your own values in. **`private` is never committed:** Git ignores it, and the pre-commit hook blocks it.

| Folder | What is in it |
| --- | --- |
| `config` | `settings.yaml` (all settings, each explained), `portals.yaml` (job portals), `secrets.yaml` (passwords, tokens, keys) |
| `input` | your resume, `candidate-answers.yaml`, `profile-facts.yaml`, `keyword-bank.yaml` |
| `input/AI accelerators` | the prompt files; the app uses `AI Accelerator 0 - For Job Tracker.txt` |
| `input/trackers` | your Excel tracker; the app only reads it |
| `output` | the daily Excel exports |
| `browser-profile` | the app's own Chrome profile with your sign-ins |
| `agent-work` | an empty folder in which the AI runs |

If a file is missing or invalid, the app does not start and lists the problems. Changes take effect after a restart. Everything in this example folder is invented.

## `profile-facts.yaml`

- `name`: your name.
- `approvedTitles`: the titles the agent may use for you.
- `employers`: each has an `id` (a short key of your choice), a `name` and `positions`.
  - A position has a `title`, a `start` and an `end`, written as `YYYY-MM`. Leave out `end` for your current position.
- `proofPoints`: achievements you can back up.
  - `id`: a short key.
  - `employer`: the `id` of one of the employers above.
  - `statement`: the fact, worded as you would defend it in an interview.
  - `skills`: names from `keyword-bank.yaml`, or `[]`.

## `keyword-bank.yaml`

- `skills`: the only skills the agent may claim for you. Each has a `name` and `synonyms`, or `[]` if there are none.

## Rules

- Unknown or repeated keys are errors, so a typing mistake cannot go unnoticed.
- Ids must be unique, and a skill name or synonym may appear only once in the whole bank.
- Put quotes around text that looks like a number or a yes/no value, e.g. `"2.0"` or `"No"`.
