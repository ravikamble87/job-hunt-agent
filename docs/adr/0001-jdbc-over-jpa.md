# ADR 0001: Use JDBC instead of JPA for persistence

**Status:** Accepted
**Date:** 2026-12-18 (written after the fact; Data JDBC has been in the build since 2026-12-09)

## Context

- The once-a-day run lock depends on one PostgreSQL statement:
  `INSERT ... ON CONFLICT (run_date) DO NOTHING RETURNING id`.
- Flyway owns the schema, which uses `jsonb`, `CHECK` constraints and the pgvector extension.
- Data access is mostly simple: insert rows, update a status, sum costs.

## Decision

Use Spring's JDBC support, not JPA/Hibernate:

- `JdbcClient` where the exact SQL matters, such as the run lock.
- Spring Data JDBC repositories for simple CRUD, when it is needed. None exist yet.

## Alternatives considered

- **JPA with Hibernate:** less SQL for connected object graphs. But standard JPA cannot
  express `ON CONFLICT`, so the lock would need a native query or handling a
  constraint-violation exception. Its change tracking and lazy loading would add
  complexity this data model does not need.
- **jOOQ:** type-safe SQL with `ON CONFLICT` support. But it adds code generation to the
  build, which is not worth it for a handful of queries.

## Consequences

- The SQL that runs, and when it runs, is visible in the code.
- Java records can be used as they are; the domain module needs no persistence annotations.
- We write more SQL by hand, and mistakes in it appear only at runtime, so queries need
  tests against real PostgreSQL (Testcontainers).
- There is no dirty checking or lazy loading: updates and joins are explicit.
- The SQL is tied to PostgreSQL. This is accepted, as the schema already is.

## When to revisit

If the model grows into deeply connected objects that are loaded and edited together.
