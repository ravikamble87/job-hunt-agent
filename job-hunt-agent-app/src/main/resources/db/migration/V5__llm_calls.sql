-- V5: the ledger records every model call: what it was for, how it ended and how long it took.
-- Nothing wrote to the table before, so the new columns need no values for old rows.

-- The kind of task replaces the coarse role (FAST, SMART, JUDGE, EMBED).
ALTER TABLE llm_cost_ledger DROP COLUMN role;
ALTER TABLE llm_cost_ledger ADD COLUMN task_type varchar(20) NOT NULL;
ALTER TABLE llm_cost_ledger ADD CONSTRAINT ck_llm_cost_ledger_task_type
    CHECK (task_type IN ('SCORE', 'EXTRACT', 'RESEARCH', 'DRAFT', 'JUDGE'));
ALTER TABLE llm_cost_ledger ADD CONSTRAINT ck_llm_cost_ledger_provider
    CHECK (provider IN ('CLAUDE', 'OLLAMA', 'GEMINI'));

-- A row is written before the call, so that calls in progress count towards the daily cap.
ALTER TABLE llm_cost_ledger ADD COLUMN outcome varchar(20) NOT NULL;
ALTER TABLE llm_cost_ledger ADD CONSTRAINT ck_llm_cost_ledger_outcome
    CHECK (outcome IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'LIMIT_REACHED', 'SIGNED_OUT'));
ALTER TABLE llm_cost_ledger ADD COLUMN duration_ms bigint;
ALTER TABLE llm_cost_ledger ADD CONSTRAINT ck_llm_cost_ledger_duration CHECK (duration_ms >= 0);
