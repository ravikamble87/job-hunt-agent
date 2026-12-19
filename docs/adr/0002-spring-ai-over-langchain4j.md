# ADR 0002: Use Spring AI instead of LangChain4j

**Status:** Accepted
**Date:** 2026-12-19 (written after the fact; the Spring AI BOM has been in the build since 2026-12-09)

## Context

- From Phase 2 on, the app calls LLMs for status checks, research and drafts: Claude in production, Ollama locally.
- It needs typed output, tool calls, embeddings with a vector store, and metrics for tokens and latency.
- The app is already built on Spring Boot 4.1 and Micrometer-based Actuator.

## Decision

Use Spring AI 2, with its version managed by the Spring AI BOM. All calls go through one gateway of our own, which writes the cost ledger and enforces the budget.

## Alternatives considered

- **LangChain4j:** mature, with a wide choice of models and its own Spring Boot integration. But it brings a second programming model next to Spring's, for features this project also gets from Spring AI.
- **The Anthropic Java SDK alone:** the most direct access to new Claude features. But Ollama, embeddings and the vector store would each need their own integration.

## Consequences

- Models are configured and injected like any other Spring bean, and calls show up in the existing metrics.
- The local and the production model can be swapped by configuration.
- Spring AI moves quickly and its API may change between versions, so the version is pinned and upgraded deliberately.
- New provider features may arrive in Spring AI later than in the provider's own SDK.

## When to revisit

If a needed Claude feature is missing in Spring AI for long. Only the gateway would have to change.
