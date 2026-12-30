# Dev log: Phase 2 — access to language models

**Date:** 2026-12-30
**Outcome:** a step can ask Claude, Ollama or Gemini with one call, without an API key. No step does so yet. `./mvnw -B verify` passes.

## What was set up

- **`LlmClient`**: `ask(context, request)` chooses the model, checks the limits, writes the ledger and shows the call in the viewer.
- **`ClaudeCliGateway`, `OllamaGateway`, `GeminiGateway`**: one provider each, and nothing but the call itself. The reasons are in [ADR 0008](../adr/0008-llm-without-an-api-key.md).
- **V5**: the ledger has the kind of task, the outcome and the duration.
- **Contract tests** run the same expectations against all three, with a stand-in for the model. **Smoke tests** ask each real model one tiny question and are skipped where it is not available.

## Issues and fixes

| # | Symptom | Root cause | Fix |
| --- | --- | --- | --- |
| 1 | A failed call reports `"subtype": "success"` and has no error text of its own | The program describes how it ended, not whether there is an answer | Only `is_error` decides; `api_error_status` and `api_error` tell a limit from a missing sign-in |
| 2 | A JSON schema cannot be passed as an argument on Windows as it is | Java does not escape quotes inside an argument | The gateway escapes them, and a test with quotes and backslashes checks what arrives |

## Decisions

- **The ledger row is written before the call**, so parallel calls count towards the cap while they run. A database lock makes counting and inserting one action.
- **The prompt goes through stdin**: arguments are limited in length and visible to other programs.
- **Claude runs without the user's plugins, MCP servers, settings and browser**, and only web tools can be allowed. A job page could contain instructions, and the model must have nothing dangerous to follow them with.
- **`ANTHROPIC_*` variables are removed** for the program, so it cannot silently bill an API key.
- **A stopped step also ends the program**, together with everything it started.
- **The judge is a different model** than the ones that score and draft.

## Known limitations

- The choice of model is fixed per kind of task. The model router, which learns from the results, comes with the morning sweep, and so do the checker's verdicts.
- A pause is kept in memory, so a restart tries again at once.
