# Settings and profile files

`settings.example.yaml` is the template for `private/settings.yaml`, the one file that configures the app. It explains every setting.

At startup the app also reads the two profile files described below, from the folder in `jobhunt.paths.profile`. The files here are samples with invented data. **Keep your real files in `private/`, which Git ignores.**

If a file is missing or invalid, the app does not start and lists the problems. Changes take effect after a restart.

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
