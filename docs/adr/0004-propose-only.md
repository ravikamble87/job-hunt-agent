# ADR 0004: The agent proposes, the user decides

**Status:** Superseded by [ADR 0009](0009-approve-then-act.md)
**Date:** 2026-12-19 (the rule has applied since the start of the project)

## Context

- The agent will read emails, job descriptions and web pages, and write messages in the user's name.
- A wrong or invented message to a recruiter cannot be taken back and harms the user's reputation.
- Text from outside can contain instructions aimed at the model (prompt injection).

## Decision

The agent never applies, sends, connects or replies. Every outward action is stored as an `action_item` with a draft and the status `PROPOSED`. The user approves it and carries it out.

## Alternatives considered

- **Full automation:** saves the most time, but one bad message costs more than all the time saved.
- **Automatic sending for "safe" messages**, such as follow-ups: the model would have to judge what is safe, and that is the judgement an injected instruction attacks.

## Consequences

- The worst result of a model error or a prompt injection is a bad draft that the user can see and discard.
- Integrations ask for read access only, where the service offers it.
- The user spends a few minutes a day on approvals, so drafts need their evidence next to them.
- A run can be repeated safely, because it changes nothing outside the app.

## When to revisit

Not planned. Any exception needs its own ADR.
