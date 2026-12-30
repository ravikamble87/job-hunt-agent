# ADR 0003: Store embeddings in PostgreSQL with pgvector

**Status:** Superseded by [ADR 0007](0007-postgresql-15-without-pgvector.md)
**Date:** 2026-12-19 (written after the fact; V1 of the schema creates the extension)

## Context

- Retrieval will search the candidate's own resume, proof points and past company research: thousands of entries, not millions.
- PostgreSQL already holds all other data.

## Decision

Use the pgvector extension in the same database. Development, tests and Compose use the image `pgvector/pgvector:pg17`.

## Alternatives considered

- **A dedicated vector database** (Qdrant, Weaviate, Pinecone): built for far larger collections. Here it would be one more system to run, secure, back up and keep in step with PostgreSQL.
- **Redis with vector search:** Redis is in the Compose stack, but as a cache. Embeddings have to survive a restart and belong with their source rows.

## Consequences

- One query can combine similarity with ordinary filters such as company or date.
- A row and its embedding are written in one transaction, so they cannot drift apart.
- The database image must include pgvector. Amazon RDS for PostgreSQL supports it.
- The vector size is fixed per column, so changing the embedding model means a migration and new embeddings.

## When to revisit

If the collection grows to millions of vectors, or similarity search slows down the rest of the database.
