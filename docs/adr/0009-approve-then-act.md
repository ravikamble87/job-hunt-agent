# ADR 0009: The user approves, then the agent acts, within caps

**Status:** Accepted; supersedes [ADR 0004](0004-propose-only.md) and the read-only rule for LinkedIn in [ADR 0005](0005-hybrid-browser-automation.md)
**Date:** 2026-12-30 (built on 2026-12-31; the automatic mode is called `DURING_SWEEP`, and [ADR 0013](0013-approve-all.md) allows approving several messages at once)

## Context

- Under ADR 0004 the user carries out every action. For applications that means many identical clicks each morning.
- Applying and writing to a person are different risks. An application sends the user's own profile to a portal. A message puts new words in the user's mouth.
- The dangers of ADR 0004 remain: model errors, and instructions hidden in job pages.

## Decision

**Applications.** The agent may apply, in one of two modes:

- `APPROVE_FIRST`, the default: the user ticks jobs in the list, and only those are applied to.
- `AUTO`: every job from the minimum score up. The user has to turn this on.

**Messages to people.** The user approves each one, after reading its final text. There is no automatic mode and no bulk sending.

In both cases:

- caps per portal and in total are enforced by the database;
- answers come only from the user's own file, never from a model's invention;
- a portal stops at a captcha, one-time password, login or warning page, without any attempt to get around it;
- jobs on a company's own site are left to the user.

**LinkedIn.** Easy Apply is allowed, for high scores only and never in parallel. It is off until the user turns it on.

## Alternatives considered

- **Stay with proposals only:** safest, but the repetitive part stays with the user.
- **Automatic from the start:** a scoring mistake would send dozens of wrong applications before anyone notices.
- **Automatic messages for simple cases:** the model would have to judge what is simple, which is what an injected instruction attacks.

## Consequences

- A mistake can now reach a portal. The caps limit how many, and the start is one automatic application per portal and day.
- **Portals may forbid automation and restrict an account.** The user accepts this. Pauses and caps keep the volume low; they do not make it allowed.
- A run is no longer free of outside effects, so a repeat must not apply twice. That needs claims in the database.

## When to revisit

After any warning from a portal: turn that portal off, then decide again.
