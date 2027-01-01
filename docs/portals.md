# Portals

One entry in `private/config/portals.yaml` is one more set of agents: refresh, search and apply. The keys are
explained in `private.example/config/portals.yaml`.

| Portal | Refresh | Search | Apply |
|---|---|---|---|
| Naukri | needs live tuning | works, seen live | works; its chat with questions needs live tuning |
| Hirist | needs live tuning | needs live tuning | needs live tuning |
| Instahyre, Wellfound | needs live tuning | needs live tuning | left to you |
| Foundit, Indeed, Cutshort, Weekday, iimjobs | not described yet | needs live tuning | left to you |
| LinkedIn | never | only the LinkedIn agents | left to you |

"Needs live tuning" means: built and tested with invented pages, but not yet seen working on the real site.

- **Cutshort is left to you on purpose.** Applying there sends a message to a recruiter, and saving the profile needs a
  declaration to be ticked.
- **Weekday is searched by skill**, not by job title: its search box needs an account, its filter does not. So
  `searchQueries` has to name a skill as Weekday writes it. Only the first 20 quick-apply jobs in India are seen.
- **Indeed is searched once a day**, because it refused the second search (403) and the app then opened no job at all.
- **Indeed is not refreshed** because its page has not accepted a file from a program so far.
- **Foundit is not refreshed** because its page does not say that an upload has worked, so it could not be verified.

## LinkedIn

LinkedIn forbids automation and may restrict an account. The agents read slowly and stop at the first warning, but the risk
stays. To switch them off, set `enabled: false` at `linkedin` in `portals.yaml`. If a page is not understood, repair the
selectors in `LinkedInPages`; nothing else knows them.

## Adding or repairing a portal

1. Open the portal in the profile of the app: `.\scripts\sign-in.ps1 <name>`.
2. Search for something and copy the address. Put `{query}` in place of your words: that is `searchUrl`.
3. Right-click a job, choose "Inspect", and look at its link. `jobLink` has to match these links and no others.
4. For `refresh`, open the page with your resume and look at the file field and at what the page says after an upload.
5. For `apply`, note the exact words on the button and what the portal says afterwards. Without this the app does not
   apply there.

The page of a job is read from its `JobPosting` data for search engines. A portal without it needs a class of its own that
implements `PortalJobSearchAgent`, like `NaukriAgent`.

If a page is not understood, the app keeps it in `private/browser-profile/page-not-understood-<site>.html`, the last one of
each site.
