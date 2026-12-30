# Architecture

What the app is meant to become, and how much of it exists. **Built** and **planned** are marked, because this page describes the target. The reasons are in the [decision records](adr/).

## The idea

Every morning the app looks for jobs, applies to the ones the user has ticked, and later finds the right people to write to. It runs on one laptop for one person.

Two rules shape everything:

1. **The user approves, then the agent acts, within caps** ([ADR 0009](adr/0009-approve-then-act.md)). Nothing goes to a person without approval of that very message.
2. **The database is the record** ([ADR 0010](adr/0010-postgresql-is-the-record.md)). Pages, exports and the Excel tracker are views of it.

## What exists

| Part | State |
| --- | --- |
| Settings file, native PostgreSQL 15, start script | Built |
| Tracker import, candidate profile, Google login | Built |
| Daily run with resume, event journal, live run viewer | Built; its eight steps are placeholders |
| Access to Claude, Ollama and Gemini, with ledger and daily cap | Built; not used by a step yet |
| Morning sweep: job table, claims against double applications, caps | Built; nothing uses them yet |
| Morning sweep: scoring | Built |
| Morning sweep: screening answers | Built; nothing uses them yet |
| Morning sweep: searching | Built for Naukri |
| Morning sweep: applying on Naukri | Built; the first application was sent on 2026-12-30 |
| Morning sweep: other portals | Planned |
| Jobs page, export, tracker copy | Planned, with the sweep |
| Finding people | Planned |
| Writing to people | Planned, last |

## Parts of the system

```mermaid
flowchart LR
    user([User]) --> pages[Web pages]
    script[run-daily.ps1] --> app
    pages --> app[Spring Boot app]
    app --> db[(PostgreSQL)]
    app --> llm[LlmClient]
    llm --> ollama[Ollama]
    llm --> claude[Claude program]
    llm --> gemini[Gemini, optional]
    app --> browser[Chrome with its own profile]
    browser --> portals[Job portals]
    app -. planned .-> files[Exports and tracker copy]
```

Everything listens on this machine only. Secrets are in one ignored file, `private/settings.yaml`.

## Stage 1: the morning sweep (planned)

```mermaid
flowchart TD
    start([Morning]) --> search[Each portal: search and read fresh jobs]
    search --> score[Score 0 to 10]
    score --> route[One route per job, across all portals]
    route --> tick{Mode}
    tick -- APPROVE_FIRST --> user[User ticks jobs]
    tick -- AUTO --> reserve
    user --> reserve[Reserve claim and cap in one transaction]
    reserve -- refused --> skip[Skip and say why]
    reserve -- reserved --> apply[Apply, one job at a time per portal]
    apply --> record[Record the result]
    route -- company site or unknown question --> manual[Apply manually list]
```

- **One agent per portal**, up to `run.max-parallel-portals` at once. Inside a portal it is one job at a time, with a random pause. A portal is an entry in the settings; its page steps are behind `PortalAgent`, the browser behind `PortalBrowser`.
- **All portals search before anyone applies.** The same job is often on several portals. Only when all are known can the best route be chosen: the company's own posting, then an in-house recruiter, then an agency.
- **Scoring** uses rules first. Only borderline scores of 6 to 8 go to a model.
- **Screening questions** are answered only from the user's own answer file. An unknown question moves the job to "Apply manually", with the question.
- **It runs beside the eight steps, not inside them**, because it waits for the user and can take longer than the 30 minutes of a run.

### No job twice, no cap exceeded

Both are guaranteed by the database, not by Java code, because several agents work at once and the app can stop at any moment.

- A job's fingerprint is made of the company, title and city, without case, punctuation, legal suffixes and seniority words. The claim table allows each fingerprint once: `INSERT ... ON CONFLICT DO NOTHING`. An agent that gets no row skips the job.
- The counters per portal and in total are raised in the same transaction, only while they are below the cap.
- After the click, an unclear result is stored as "unconfirmed" and never retried by itself. A missed application is better than a double one.

## Stage 2: find the people (planned)

```mermaid
flowchart LR
    jobs[Applied jobs and manual jobs from 8 up] --> contacts
    targets[Target companies] --> research[Research agent]
    targets --> posts[Hiring-posts agent]
    research --> contacts[Contacts agent]
    posts --> contacts
    contacts --> drafts[Drafts]
    drafts --> check[Checker]
    check --> user{User approves each one}
    user --> send[Send]
```

- **Research and hiring posts run in parallel**; neither needs the other.
- **Contacts come from the cheapest source that has them:** the job post, the user's own tracker, the company's public pages, the poster shown on LinkedIn, then lookup services within their free limits.
- **Each contact has a trust label.** A guessed address is marked as unverified and cannot be written to ([ADR 0011](adr/0011-contact-data-and-email.md)).

## Guardrails

| Guardrail | What it does | State |
| --- | --- | --- |
| One way to a model | `LlmClient` applies limits, writes the ledger and shows each call | Built |
| Tools of a model | Only web search and web pages; no files, commands, browser or plugins | Built |
| Pause | After a limit or a missing sign-in the AI pauses; nothing crashes | Built |
| Checker | Rules check every output; a different model judges a sample, and everything that goes to a person. No model grades its own work | Planned |
| Gates | A portal stops at a captcha, one-time password, login or warning page, and the others go on. No attempt to get around it | Built |
| Caps | Per portal, in total, and for LinkedIn invitations and messages | Applications built; LinkedIn planned |
| Sign-ins | The browser profile holds them; the app never sees a portal password | Planned |

Text from job pages and emails is untrusted everywhere. It can contain instructions, so it is passed to models as data, and whatever comes back is checked before use.

## Choosing a model

Today the choice is fixed per kind of task: scoring and extraction use Ollama, research and drafts use Claude, and judging uses a different Claude model. A setting can pin another.

The planned router tries rules first, then Ollama, then Gemini if it is set up, then Claude, and takes the first that is good enough. It keeps a scorecard per kind of task and model: how often the checker agreed, cost and speed. **Free first; paid only when truly needed.**

## Where to look in the code

`CLAUDE.md` lists the packages. The tables are in `job-hunt-agent-app/src/main/resources/db/migration`, and the [build journal](dev-log/) tells the story of each part.
