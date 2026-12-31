-- V11: the model that checks others is called the verifier.
ALTER TABLE llm_cost_ledger DROP CONSTRAINT ck_llm_cost_ledger_task_type;
UPDATE llm_cost_ledger SET task_type = 'VERIFY' WHERE task_type = 'JUDGE';
ALTER TABLE llm_cost_ledger ADD CONSTRAINT ck_llm_cost_ledger_task_type
    CHECK (task_type IN ('SCORE', 'EXTRACT', 'RESEARCH', 'DRAFT', 'VERIFY'));
