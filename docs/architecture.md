# Architecture

The app looks for jobs once a day, writes drafts, and acts on what the user approves. It runs on one laptop for one person. The reasons are in the [decision records](adr/) and in [decisions.md](decisions.md).

Three rules shape everything:

1. **The user approves, then the agent acts, within limits** ([ADR 0009](adr/0009-approve-then-act.md), [ADR 0013](adr/0013-approve-all.md)).
2. **The database is the record** ([ADR 0010](adr/0010-postgresql-is-the-record.md)). Pages and exports are views of it.
3. **Free first.** Rules, then a local model, then Claude on the user's plan. A service that costs money has to be allowed on the Settings page.

## The day

```mermaid
flowchart TD
    start([Logon or button]) --> lock{Already run today?}
    lock -- yes --> nothing[Nothing starts]
    lock -- no --> p1
    lock -- no --> p2
    subgraph portals [Phase 1: job portals, side by side]
        p1[Refresh the profile] --> s[Search and read] --> score[Score 0 to 10] --> dedupe[One action per job, across portals]
    end
    subgraph linkedin [One slow visitor on LinkedIn]
        p2[Phase 2: hiring posts] --> p3[Phase 3: target companies, their jobs and people]
    end
    dedupe --> proposed[(Proposed actions)]
    p2 --> proposed
    p3 --> proposed
    proposed --> user{Phase 4: the user}
    user -- approves --> send[Senders: apply, invite, message, e-mail]
    user -- rejects --> closed[Closed]
    send --> limit{Within the daily limits?}
    limit -- no --> wait[Waits for the next day] --> send
    limit -- yes --> result[Sent, not sent, or not sure]
    dedupe --> p5
    p3 --> p5[Phase 5: replies, archive, Excel file]
```

With `apply.mode: DURING_SWEEP` the portals phase applies to good jobs at once. Messages to people always wait for the user.

## The parts

```mermaid
flowchart LR
    subgraph outside [Adapters]
        web[Web pages]
        tray[Windows icon]
        chrome[Chrome with Playwright]
        models[Ollama, Claude, Gemini]
        gmail[Gmail]
        excel[Excel]
    end
    subgraph core [Core]
        run[run: phases and agents]
        sweep[sweep: portals]
        linkedin[linkedin]
        company[company]
        outreach[outreach: people, drafts, sending]
        verify[verify]
        llm[llm: router, ledger]
    end
    db[(PostgreSQL)]
    web --> run & outreach
    tray --> run
    run --> sweep & linkedin & company & outreach
    sweep & linkedin -- PortalBrowser --> chrome
    outreach -- MailSender --> gmail
    outreach -- Exporter --> excel
    sweep & linkedin & company & outreach --> verify --> llm -- LlmGateway --> models
    core --> db
```

| Agent of the design | Interface | Implementation |
| --- | --- | --- |
| Portal refresh | `PortalRefreshAgent` | `ResumeRefreshAgent` |
| Portal search | `PortalJobSearchAgent` | `NaukriAgent`, `GeneralJobSearchAgent` for all others |
| Scorer | `JobMatchScorer` | `RuleJobScorer`, then `BorderlineJobScorer` |
| Posts, jobs and people on LinkedIn | `LinkedInPostScout`, `LinkedInJobSearcher`, `LinkedInContactFinder` | `BrowserPostScout`, `BrowserJobSearcher`, `BrowserContactFinder` |
| Company research | `TargetCompanyResearcher` | `AcceleratorResearcher` |
| Drafts | `OutreachDrafter` | `LinkedInInviteDrafter`, `LinkedInMessageDrafter`, `EmailDrafter` |
| Sending | `OutreachSender` for messages, `PortalApplier` for applications | `ApprovedMessageSender`; `NaukriApplier`, `GeneralApplier` |
| Verifier | `OutputVerifier` | `RulesThenModelVerifier` |

## What the database guarantees

Several agents work at once and the app can stop at any moment, so these rules are constraints and single statements, not Java code.

- **One run per day:** a unique date.
- **One application per job:** the fingerprint of company, title and city is unique in `application_claim`, and among the APPLY actions.
- **No limit exceeded:** a counter is raised in the same transaction that takes the work, and only while it is below the limit.
- **One contact per job:** a unique constraint on `action_job`. If there is one person for several jobs, they get one message about all of them.
- **One visitor per website:** a unique index on running agents.
- **Nothing is deleted:** a trigger refuses to delete actions and contacts.

## When something is unclear

After the last click, an unclear result is stored as "sent, not sure" and never repeated. A missed application is better than a double one.

## Guardrails

| Guardrail | How |
| --- | --- |
| Captcha, one-time password, sign-in, warning page | The agent stops, a banner says so, the others go on. No attempt to get around it |
| Checks | Rules check every result: form, length, numbers, claims the user never makes. Then another model than the author checks it. A failed check means one more try, then the row says "please check" |
| Text from outside | Passed to models as data. Models have no tools but web search, and only for the research. The pages show it as text only |
| Cost | Every call is in the ledger before it starts, with the most it can cost. Limits per day, per call and per month |
| Secrets | Only in `private`; a hook blocks commits. The app never sees the password of a portal |
| Access | The app listens on this computer only; one Google account may sign in |

## Later in the cloud

Another adapter for the browser (its sign-ins live in a local profile) and another way to start the run would be needed. The profile `desktop` is simply left out, and the `Dockerfile` builds the image. Search over past documents (RAG) is not built; see [ADR 0007](adr/0007-postgresql-15-without-pgvector.md).
