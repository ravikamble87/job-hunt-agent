# ADR 0007: Native PostgreSQL 15, without pgvector for now

**Status:** Accepted; supersedes [ADR 0003](0003-pgvector-in-postgres.md)
**Date:** 2026-12-30

## Context

- The app now runs directly on one Windows laptop, without Docker. PostgreSQL 15 is already installed there.
- V1 ran `CREATE EXTENSION vector`. That installation has no pgvector, so the first migration would fail.
- Nothing uses the extension: no table has a vector column and there is no retrieval code yet.

## Decision

- Use the installed PostgreSQL 15. Tests in containers and the optional Compose setup use `postgres:15`, so all of them match.
- Remove `CREATE EXTENSION vector` from V1. Flyway migrations are otherwise never edited; this one exception is safe because every database starts empty.

## Alternatives considered

- **Install pgvector on Windows:** it has to be compiled with Visual Studio build tools, for a feature that does not exist yet.
- **Create the extension only if it is available:** V1 would then give different databases on different machines.
- **Drop it in a later migration:** V1 runs first and would still fail.
- **Upgrade to PostgreSQL 17:** a second server on the laptop, with nothing gained today.

## Consequences

- A database created with the old V1 fails Flyway's checksum check and has to be created again.
- Retrieval needs its own migration, and pgvector or another store, when it is built.

## When to revisit

When the first feature needs embeddings.
