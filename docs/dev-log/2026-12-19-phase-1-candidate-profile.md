# Dev log: Phase 1, Task 2 — candidate profile and keyword bank

**Date:** 2026-12-19
**Outcome:** the app loads `profile-facts.yaml` and `keyword-bank.yaml` from a private folder at startup and returns them from `GET /api/profile`; `./mvnw -B verify` passes (98 tests).

## What was set up

- `app/profile`: typed records for both files, `ProfileLoader`, the endpoint, and a failure analyzer that turns invalid files into a short startup message.
- `PROFILE_CONFIG_DIR` names the folder and is **required**: the app does not start without a valid profile.
- `config-samples/`: both files with invented data, and a README that documents the format.
- Tests always use the samples. `src/test/resources/config/application.yml` sets that path literally, so a real `PROFILE_CONFIG_DIR` on the machine is never read by tests.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | Two parameterized tests failed with `CsvParsingException` before running any case | `@CsvSource` uses `'` as its quote character, and the YAML snippets in the table contain `'` | Set another `quoteCharacter` |
| 2 | The private config folder exists, but is empty | The files had not been written yet | Defined the format from the task description; the real files still have to be written |

## Decisions

- **Own loader instead of `@ConfigurationProperties`.** Profile data is not application configuration: environment variables must not be able to override it, and unknown keys must be errors.
- **SnakeYAML parses, Jackson maps to records.** Both were already there, so no new library. `SafeConstructor` never creates classes named in a file.
- **Text must be text.** YAML reads an unquoted `No` as false and `2.0` as a number. Turning those back into strings would silently change a fact, so they are rejected.
- **References are checked:** a proof point must name a known employer and only skills from the keyword bank. A term may belong to one skill only, so a keyword match is never ambiguous.
- **All problems are reported together**, so the files can be fixed in one go.

## Known limitation

Changes to the files take effect after a restart.

## Next

Task 3: run lifecycle.
