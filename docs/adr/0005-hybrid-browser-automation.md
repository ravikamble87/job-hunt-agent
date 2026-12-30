# ADR 0005: Hybrid access to sources, with read-only browser automation for LinkedIn

**Status:** Accepted, except that LinkedIn is no longer read-only: see [ADR 0009](0009-approve-then-act.md)
**Date:** 2026-12-19 (decision made; nothing is built yet)

## Context

- Gmail and Google Calendar have official APIs. Many company careers pages can be read over plain HTTP.
- LinkedIn offers no public API for a member's own messages, contacts or job research.
- LinkedIn's terms forbid automated access. An account that is noticed can be restricted or closed.

## Decision

Use an official API or plain HTTP wherever one exists, and a browser only where there is no other way.

For LinkedIn, the user accepts the risk under these limits:

- **read-only:** no messages, connection requests, likes or profile changes;
- **low volume:** a few pages per daily run, at human speed, never in parallel;
- **the user's own signed-in browser session:** no stored password, no extra accounts;
- **stop at the first obstacle:** no attempt to get around a captcha, warning or rate limit. The step reports a gap and the run ends as `PARTIAL`.

## Alternatives considered

- **No LinkedIn:** no risk, but most information about hiring managers and referrals would be missing.
- **A third-party scraping service:** moves the work elsewhere, but not the violation, and shares personal data with one more company.
- **Browser automation for everything:** one mechanism, but slower and more fragile than the APIs that exist.

## Consequences

- The risk to the LinkedIn account is reduced, not removed.
- Everything has to work without LinkedIn. LinkedIn's notification emails in Gmail are the fallback.
- Page layouts change, so these readers will break from time to time and must fail with a clear reason.
- Page content is untrusted input for the model (see [ADR 0004](0004-propose-only.md)).

## When to revisit

After any warning from LinkedIn: stop at once, then decide again.
