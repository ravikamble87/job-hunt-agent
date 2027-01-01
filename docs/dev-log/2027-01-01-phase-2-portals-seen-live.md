# Dev log: Phase 2 — the portals seen live for the first time

**Date:** 2027-01-01
**Outcome:** the first run that reached all portals showed what the invented pages could not. Four problems are fixed; the new links still have to be seen live.

## Issues and fixes

| Issue | Root cause | Fix |
| --- | --- | --- |
| Every score of a job was rejected and done twice, and paid calls replaced the free model | The second local model was asked whether a rating is wrong, and answered with its own opinion about the fit | `BorderlineJobScorer` no longer asks a second model. The rules check the form, and the score may still move by 2 points at most |
| The jobs of a first search were lost when the site refused the second | `PortalSearch` stored the jobs only after the last search | They are stored before the agent stops. No page is opened after a refusal |
| Three portals "found" menus, cities and page numbers | The general link `/job` also matches `/jobs/...` | Each has a `jobLink` of its own in `portals.yaml`, with a test against the links that came in |
| Jobs such as "Technical Lead" were never opened | Without Java in the title the rules give 3 points, and some lists show nothing but titles | Such a title is opened if it sounds like software, after all clearer ones and within the same limit |
| Nobody could see why a page was not understood | Only applying kept the page, in one file for all sites | Searching and refreshing keep it too, one file per site |

## Decisions

- **Captchas and refusals stay a reason to stop.** The app does not try to get around them. A portal that always does this can be switched off.
- **`keepPage` moved to `PortalTab`.** It reads the page and changes nothing on it, so searching still cannot click.
- **The links for Instahyre and Wellfound are from general knowledge** of their addresses. If they are wrong, the agent now stops and keeps the page instead of storing menus.

## Known limitations

- Earlier rejections of scores still count in the scorecard of the models. Both models have them, so the free one is asked first again.
- The menus that were stored as jobs have 0 points and disappear into the archive once no search has shown them for 21 days.
