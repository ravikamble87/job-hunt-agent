-- V13: each model call says which agent made it and what it was about, so that the dashboard can
-- show the question and the answer next to the result.
ALTER TABLE llm_cost_ledger DROP COLUMN step_id;
ALTER TABLE llm_cost_ledger DROP COLUMN jd_id;
-- So far only the scorer asked a model.
ALTER TABLE llm_cost_ledger ADD COLUMN agent varchar(40) NOT NULL DEFAULT 'JOB_SCORER';
ALTER TABLE llm_cost_ledger ALTER COLUMN agent DROP DEFAULT;
ALTER TABLE llm_cost_ledger ADD CONSTRAINT ck_llm_cost_ledger_agent
    CHECK (agent IN ('COMPANY_RESEARCH', 'EMAIL_DRAFTER', 'EXPORTER', 'INVITE_DRAFTER', 'JOB_SCORER', 'LINKEDIN_CONTACT_FINDER', 'LINKEDIN_JOB_SEARCH', 'LINKEDIN_POST_SCOUT', 'MESSAGE_DRAFTER', 'OUTPUT_VERIFIER', 'OUTREACH_SENDER', 'PORTAL_REFRESH', 'PORTAL_SEARCH'));
ALTER TABLE llm_cost_ledger ADD COLUMN subject varchar(260);
ALTER TABLE llm_cost_ledger ADD COLUMN prompt text;
ALTER TABLE llm_cost_ledger ADD COLUMN reply text;
CREATE INDEX ix_llm_cost_ledger_subject ON llm_cost_ledger (subject, id);

ALTER TABLE verification ALTER COLUMN subject TYPE varchar(260);
ALTER TABLE verification ADD CONSTRAINT ck_verification_agent
    CHECK (agent IN ('COMPANY_RESEARCH', 'EMAIL_DRAFTER', 'EXPORTER', 'INVITE_DRAFTER', 'JOB_SCORER', 'LINKEDIN_CONTACT_FINDER', 'LINKEDIN_JOB_SEARCH', 'LINKEDIN_POST_SCOUT', 'MESSAGE_DRAFTER', 'OUTPUT_VERIFIER', 'OUTREACH_SENDER', 'PORTAL_REFRESH', 'PORTAL_SEARCH'));

-- The limits are in the settings (cost.monthlyLimitInr).
DROP TABLE budget;

-- Paid services the user has allowed.
CREATE TABLE paid_approval (
    service      varchar(60) NOT NULL,
    approved_at  timestamptz NOT NULL,
    CONSTRAINT pk_paid_approval PRIMARY KEY (service)
);
