# Dev log: Phase 1, Task 1 — tracker import

**Date:** 2026-12-19
**Outcome:** `POST /api/import/tracker?dryRun=true|false` imports companies and hiring signals from the job-search spreadsheet; `./mvnw -B verify` passes (73 tests).

## What was set up

- `app/tracker`: the workbook reader and parser, the upsert repository, the import service and the endpoint. Excel is read with Apache POI 6.0.1, pinned in the parent POM.
- `TRACKER_XLSX_PATH` holds the path. The app starts without it; only the import then fails.
- The report counts rows read, companies inserted, updated and unchanged, and signals added. It lists skipped rows, cells that could not be understood, and possible duplicate names.
- Errors: 404 for a missing file or unset path, 423 for a file that cannot be read (usually locked), 422 for a wrong format, sheet or column.
- The app now listens on 127.0.0.1 only, because there is no login before Task 6. The container image sets `SERVER_ADDRESS=0.0.0.0`; there the published port is the limit.
- Tests build small workbooks with made-up companies.

Checked by hand with the real file and a throwaway database: the dry run and the real import reported the same counts, a second import changed nothing, and the file's hash and timestamp stayed the same.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | Sheets not found by their names | The real sheet names start with an emoji | Compare only the end of the name |
| 2 | Scores do not look like `8 - immediate` | The real cells read `9/10 – Immediate (0–3 months)`, and the column is the hiring probability | `ScoreCell` accepts both forms; the value goes to `hiring_probability` and `hiring_timeline`, and `signal_score` comes from the Signal Score column |

## Decisions

- **The file is read into memory, then parsed.** It is open only briefly, and POI never gets a handle it could save through.
- **A dry run does the real writes and rolls them back**, so its report cannot differ from a real import. Side effect: it uses up identity values, which leaves gaps in the ids.
- **`dryRun` defaults to true**, so a call without parameters changes nothing.
- **The upsert updates only when a value differs** (`ON CONFLICT ... DO UPDATE ... WHERE ... IS DISTINCT FROM`). A repeat import writes no rows, and the report can tell updated from unchanged.
- **Blank cells keep the stored value**, and `status` and `source` are never overwritten.
- **Unclear text is reported, not guessed.** `8 - 9` is a range and `Hybrid` is not one of the four remote models, so both stay empty.
- **Only case and spacing are ignored when matching names.** "Globex" and "Globex – Pune" may be different targets, so they are reported as possible duplicates and not merged.
- **Columns are found by heading**, so moving a column is harmless and a missing one is an error.

## Known limitations

- Excel lets other programs read a workbook it has open, so an import then uses the last saved version. Only a real lock gives the 423 error.
- The lock test runs only on Windows, because Linux (CI) does not enforce file locks.
- Rewording a signal in the spreadsheet adds a new signal; the old one stays.
- "Other Signals Observed" has no S.M.A.R.T category and is not imported.

## Next

Task 2: candidate profile and keyword bank.
