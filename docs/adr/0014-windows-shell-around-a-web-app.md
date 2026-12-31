# ADR 0014: A Windows shell around a web app

**Status:** Accepted
**Date:** 2026-12-31

## Context

The app should feel like a Windows program that starts at logon, and later run in the cloud with the same code.

## Decision

- The core is a normal Spring Boot web app. Browser, models, mail, Excel and the user interface are behind interfaces.
- The package `desktop` adds an icon next to the clock and opens the pages in a window of Edge without tabs. It is active only in the profile `desktop`.
- `jpackage` puts the jar and its own Java into one folder. A PowerShell script copies it and makes the shortcuts.

## Alternatives considered

- **JavaFX or Swing:** a second user interface to build and maintain, of no use in the cloud.
- **Electron:** adds a second runtime beside Java.
- **A Windows service:** cannot show Chrome windows to the user, which signing in needs.

## Consequences

- The program needs about 460 MB, mostly Playwright and Java.
- Sign-in with Google also works here, because the pages are ordinary web pages.
- In the cloud, the browser profile with its sign-ins would need another solution.
