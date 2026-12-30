# ADR 0011: Contact data and emails to people

**Status:** Accepted
**Date:** 2026-12-30 (decision made; nothing is built yet)

## Context

- A message to the right person helps more than another application.
- Names and addresses belong to other people, who did not give them to this app.
- An email to a guessed address bounces, or reaches a stranger, and harms the sender's reputation.

## Decision

**Finding.** Only for jobs the user applied to, or that score 8 or more. The order is: the person who posted the job, the recruiter, the likely hiring manager. Sources are used from the cheapest on: the post itself, the user's own tracker, public company pages, the poster shown on an open LinkedIn job, then lookup services within their free limits.

**Storing.** Work contacts only, with source, date and a trust label: published, verified, unverified or not found. Deleting a person also blocks a new lookup. Contacts never go into the public repository or a "safe to share" export.

**Writing.** The user reads and sends each email. First the app only creates a draft in Gmail; a send button comes later. At most 5 a day, one person per job, one follow-up as a new draft, and never to an unverified address.

## Alternatives considered

- **Guessing addresses from a pattern and sending:** cheap, but wrong addresses are the quickest way into spam filters.
- **Collecting contacts for all companies in advance:** far more personal data than is needed.
- **Visiting LinkedIn profiles in bulk:** against its terms, and the likeliest way to lose the account.
- **A mail password in the settings:** gives access to the whole mailbox. Google's permission screen allows less and can be revoked.

## Consequences

- Many jobs will have no contact, and the app says so instead of guessing.
- Free lookup limits allow about two people per working day, so the best jobs come first.
- Mail access is a permission of its own, separate from the login to the app.

## When to revisit

Before sending from the app itself is built, and if anyone objects to being contacted.
