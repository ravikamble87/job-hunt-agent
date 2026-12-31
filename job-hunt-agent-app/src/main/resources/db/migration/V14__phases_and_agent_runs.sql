-- V14: a run has phases that do not need each other, and every agent keeps its own journal.

-- The steps were placeholders and their events invented practice stories.
DROP TABLE run_event;
DROP TABLE run_step;
ALTER TABLE daily_run DROP COLUMN mode;
ALTER TABLE daily_run DROP COLUMN last_event_seq;

CREATE TABLE run_phase (
    run_id       bigint      NOT NULL,
    phase        varchar(30) NOT NULL,
    status       varchar(30) NOT NULL,
    message      text,
    attempt      smallint    NOT NULL DEFAULT 1,
    started_at   timestamptz NOT NULL,
    deadline_at  timestamptz NOT NULL,
    finished_at  timestamptz,
    CONSTRAINT pk_run_phase PRIMARY KEY (run_id, phase),
    CONSTRAINT fk_run_phase_run FOREIGN KEY (run_id) REFERENCES daily_run (id) ON DELETE CASCADE,
    CONSTRAINT ck_run_phase_phase CHECK (phase IN ('PORTALS', 'LINKEDIN_POSTS', 'TARGET_COMPANIES', 'CONTACTS_AND_ACTIONS', 'CLOSE_AND_EXPORT')),
    CONSTRAINT ck_run_phase_status CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'PARTIAL', 'SKIPPED_ALREADY_RAN')),
    CONSTRAINT ck_run_phase_attempt CHECK (attempt >= 1)
);

-- What was the run of a portal is now the run of any agent. "portal" is the place it works at,
-- also "linkedin", "web" or "files". The unique index on it lets one agent work at a place at a
-- time, which for LinkedIn is the promise of a single session.
ALTER TABLE portal_run RENAME TO agent_run;
ALTER TABLE agent_run RENAME CONSTRAINT pk_portal_run TO pk_agent_run;
ALTER TABLE agent_run RENAME CONSTRAINT ck_portal_run_status TO ck_agent_run_status;
ALTER TABLE agent_run RENAME CONSTRAINT ck_portal_run_finished TO ck_agent_run_finished;
ALTER INDEX uq_portal_run_running RENAME TO uq_agent_run_running;
ALTER TABLE agent_run ADD COLUMN agent varchar(40);
UPDATE agent_run SET agent = CASE purpose WHEN 'APPLY' THEN 'OUTREACH_SENDER' ELSE 'PORTAL_SEARCH' END;
ALTER TABLE agent_run ALTER COLUMN agent SET NOT NULL;
ALTER TABLE agent_run ADD CONSTRAINT ck_agent_run_agent
    CHECK (agent IN ('COMPANY_RESEARCH', 'EMAIL_DRAFTER', 'EXPORTER', 'INVITE_DRAFTER', 'JOB_SCORER', 'LINKEDIN_CONTACT_FINDER', 'LINKEDIN_JOB_SEARCH', 'LINKEDIN_POST_SCOUT', 'MESSAGE_DRAFTER', 'OUTPUT_VERIFIER', 'OUTREACH_SENDER', 'PORTAL_REFRESH', 'PORTAL_SEARCH'));
ALTER TABLE agent_run DROP COLUMN purpose;
ALTER TABLE agent_run ADD COLUMN run_id bigint;
ALTER TABLE agent_run ADD CONSTRAINT fk_agent_run_run FOREIGN KEY (run_id) REFERENCES daily_run (id) ON DELETE SET NULL;
CREATE INDEX ix_agent_run_run ON agent_run (run_id);
CREATE INDEX ix_agent_run_started_at ON agent_run (started_at);

ALTER TABLE portal_run_event RENAME TO run_event;
ALTER TABLE run_event RENAME COLUMN portal_run_id TO agent_run_id;
ALTER TABLE run_event RENAME CONSTRAINT pk_portal_run_event TO pk_run_event;
ALTER TABLE run_event RENAME CONSTRAINT fk_portal_run_event_run TO fk_run_event_agent_run;
ALTER TABLE run_event RENAME CONSTRAINT ck_portal_run_event_kind TO ck_run_event_kind;
ALTER INDEX ix_portal_run_event_run RENAME TO ix_run_event_agent_run;

-- The subject of a call says more than its run did.
ALTER TABLE llm_cost_ledger DROP COLUMN run_id;
