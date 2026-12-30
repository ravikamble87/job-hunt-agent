# ADR 0008: Language models without an API key

**Status:** Accepted
**Date:** 2026-12-30

## Context

- The app is used by one person, who already pays for a Claude subscription and has a laptop that runs small local models.
- An API key would add a second bill and one more secret to protect.
- Most calls are simple, such as reading fields from a job description. A few need a strong model, such as research and drafts.

## Decision

Three providers behind the interface `LlmGateway`:

- **Claude** through the Claude Code program (`claude -p`), signed in with the user's subscription. Never `--bare`, which ignores that sign-in.
- **Ollama** through Spring AI, for simple tasks.
- **Gemini** on its free tier, only if a key is set.

`LlmClient` is the only way to them. It chooses the model per task, keeps the daily cap, writes the ledger and shows every question and answer in the run viewer.

## Alternatives considered

- **The Anthropic API:** cleaner to call and better documented limits, but billed per token on top of the subscription.
- **Only local models:** free and private, but not good enough for research and drafts.
- **Spring AI for all three:** it has no client for the Claude program, and its Gemini starter does not start without a key.

## Consequences

- Each Claude call starts a process, which takes about a second longer than an HTTP call.
- The subscription's limits are shared with the user's own work. A daily cap in the app protects that, and after a limit the app shows "AI paused" and tries again half an hour later.
- Claude's cost in the ledger is an estimate at list prices, not money spent. The rupee budget in the table `budget` is therefore not enforced; it is meant for a provider that is paid per call.
- The program's output format can change with an update. Smoke tests with the real program notice that.
- Google may use what is sent to its free tier to improve its products. Gemini stays off unless the user adds a key, and it is never chosen without being named.

## When to revisit

If the subscription's terms or limits no longer fit an automated daily run, or `--bare` becomes the default of `claude -p`.
