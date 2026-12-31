# How the tracker maps to the database

The daily export (`private/output/Job_Search_Tracker_<date>.xlsx`) has the sheets and columns of the tracker. This page says where each column comes from. It holds column names only. "User" means that only the user knows it: the app leaves the cell empty, and what is already in the tracker stays. Columns are found by the beginning of their heading, so they may be moved.

Rows that are in the tracker stay as they are. The app adds rows below them for what it found itself, except for companies, people and actions that have a row already.

## Company Heat Signals

| Column | Comes from |
| --- | --- |
| Rank | Position in the export |
| Company Name | `company.name` |
| Industry / Sector | `company.segment` |
| S, M, A, R, T (five columns) | `company_signal.description` with that `smart_category` |
| Other Signals Observed | `company_research.other_signals` |
| Signal Score | `company.signal_score` |
| Signal Recency | `company_research.signal_recency` |
| No. of Signals | Number of rows in `company_signal` |
| Priority Tier | `company.bucket` |
| Likely Hiring Need | `company_research.likely_hiring_need` |
| Hidden Gem? | `company.hidden_gem` |
| Signal Source / URL | `company_signal.source_url` |
| Analyst Notes | `company.notes` |

## Role & Problem Mapping

| Column | Comes from |
| --- | --- |
| Rank, Company Name | as above |
| Role 1 (Most Likely), Role 2, Role 3 / Stretch | `company_research.role_1` to `role_3` |
| Core Problem They Face | `company_research.core_problem` |
| Business Pain Point | `company_research.business_pain` |
| Seniority Level Likely Needed | `company_research.seniority` |
| My Fit Score | `company_research.fit_score` |
| Notes / Customisation Angle | `company_research.fit_notes` |

## Contact Discovery

| Column | Comes from |
| --- | --- |
| Rank, Company Name | Position, `contact.company` |
| Target Hiring Manager Title | `contact.role` |
| Target Function / Dept | `contact.department` |
| Manager Name | `contact.name` |
| LinkedIn Profile URL | `contact.linkedin_url` |
| Email Address | `contact.email` |
| Email Tool Used | `contact.source` |
| Mutual Connections | `contact.mutual_connections` |
| Warm Path / Common Ground | `contact.common_ground` |
| 2nd Degree Connector | User |
| Connection Requested? | An `action` of type `LINKEDIN_INVITE` that was sent |
| Connected? | `contact.connected` |
| Message Sent? | An `action` of type `LINKEDIN_MESSAGE` or `EMAIL` that was sent |
| Contact Notes | `contact.notes` |

## Outreach Tracker

| Column | Comes from |
| --- | --- |
| Rank, Company Name, Contact Name | Position, `contact.company`, `contact.name` |
| Channel | `action.type` |
| Signal-Based Hook | Titles of the jobs in `action_job` |
| Message Subject / Opening Line | `action.subject`, else the first line of `action.draft_text` |
| Date Sent | `action.sent_at` |
| Date Followed Up 1, Date Followed Up 2 | User (the app sends no follow-ups) |
| Response Received? | `action.reply` |
| Response Summary | `action.reply_summary` |
| Interview Invited?, Interview Date | `action.interview_on` |
| Current Stage | `action.status` |
| Next Action | `action.next_step` |
| Outreach Notes | `action.notes` |

## Next Steps

| Column | Comes from |
| --- | --- |
| Action ID (or #) | `action.id`, written as `JHA-<id>` |
| Date, When | `action.created_at` |
| Company, Contact | The job or the contact of the action |
| Action | `action.type` and the titles of its jobs |
| Channel, Type | `action.type` |
| Status | `action.status` |
| Draft / Notes (NOT sent) | `action.draft_text` |
| Tracker row | Empty |

Of several sheets whose name starts with "Next Steps", the one without a date in its name is used. The others are history and stay as they are.

## Deep Company Research

| Column | Comes from |
| --- | --- |
| Rank, Company | as above |
| 1. What is happening | `company_research.whats_happening` |
| 2. Why attractive now | `company_research.why_now` |
| 3. S.M.A.R.T signals and hiring | `company_research.signals_to_hiring` |
| 4. Problems they face | `company_research.problems_capabilities` |
| 5. Hiring probability & timeline | `company.hiring_probability`, `company.hiring_timeline`, `company_research.hiring_outlook` |
| 6. Roles likely to open | `company_research.roles_outlook` |
| 7. Who to approach | `company_research.who_to_approach` |
| 8. Outreach angles | `company_research.outreach_angles` |
| 9. Red flags | `company_research.red_flags` |
| Remote model (Accelerator 9) | `company.remote_model` |
| Priority tier | `company.bucket` |
| Sources | `company_research.sources` |

## Sheets that are not filled

- **How to Use** is text.
- **Pipeline Dashboard** and **Remote Summary** consist of formulas over the other sheets. Excel recalculates them when the file is opened.

## Where the names of the specification are

| Specification | Table | Why |
| --- | --- | --- |
| `job` | `job_posting` | Exists and is filled; a rename would only cost history |
| `job_fingerprint` | `application_claim` (`UNIQUE (fingerprint)`) and `action_job` (`UNIQUE (job_id, kind)`) | Together they stop a second application, also across portals and days |
| `target_company` | `company`, `company_signal`, `company_research` | Same reason |
| `action` | `action`, `action_job`, `action_history` | A message can be about several jobs |
| `daily_cap_counter` | `daily_counter` | One row per day and counter, such as `apply:naukri` or `linkedin:invite` |
| `run` | `daily_run` | Its `UNIQUE (run_date)` is the once-a-day lock |
