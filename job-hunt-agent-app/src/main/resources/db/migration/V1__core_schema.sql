-- V1: core schema for the daily run, its steps, proposed actions and LLM cost tracking.
-- Conventions: bigint identity keys, timestamptz for all instants, varchar + CHECK for
-- enum-like columns (values mirror the Java enums in job-hunt-agent-domain).

CREATE EXTENSION IF NOT EXISTS vector;

-- One row per daily run; the UNIQUE run_date is the once-a-day run lock.
CREATE TABLE daily_run (
    id             bigint GENERATED ALWAYS AS IDENTITY,
    run_date       date        NOT NULL,
    mode           varchar(20) NOT NULL,
    trigger_type   varchar(20) NOT NULL,
    status         varchar(30) NOT NULL,
    started_at     timestamptz NOT NULL DEFAULT now(),
    finished_at    timestamptz,
    error_message  text,
    CONSTRAINT pk_daily_run PRIMARY KEY (id),
    CONSTRAINT uq_daily_run_run_date UNIQUE (run_date),
    CONSTRAINT ck_daily_run_mode CHECK (mode IN ('FULL', 'ACTIVE_ONLY')),
    CONSTRAINT ck_daily_run_trigger_type CHECK (trigger_type IN ('LOGON', 'SCHEDULE', 'MANUAL')),
    CONSTRAINT ck_daily_run_status CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'PARTIAL', 'SKIPPED_ALREADY_RAN')),
    CONSTRAINT ck_daily_run_finished_after_start CHECK (finished_at IS NULL OR finished_at >= started_at)
);

-- One row per Accelerator 0 step (1-8) within a run; shown as a card on the dashboard.
CREATE TABLE run_step (
    id              bigint GENERATED ALWAYS AS IDENTITY,
    run_id          bigint        NOT NULL,
    step_no         smallint      NOT NULL,
    name            varchar(100)  NOT NULL,
    status          varchar(30)   NOT NULL,
    input_json      jsonb,
    prompt_version  varchar(50),
    output_json     jsonb,
    evidence_json   jsonb,
    guardrail_json  jsonb,
    cost_inr        numeric(10,4) NOT NULL DEFAULT 0,
    started_at      timestamptz   NOT NULL DEFAULT now(),
    finished_at     timestamptz,
    CONSTRAINT pk_run_step PRIMARY KEY (id),
    CONSTRAINT fk_run_step_run FOREIGN KEY (run_id) REFERENCES daily_run (id) ON DELETE CASCADE,
    CONSTRAINT uq_run_step_run_step_no UNIQUE (run_id, step_no),
    CONSTRAINT ck_run_step_step_no CHECK (step_no BETWEEN 1 AND 8),
    CONSTRAINT ck_run_step_status CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'PARTIAL', 'SKIPPED_ALREADY_RAN')),
    CONSTRAINT ck_run_step_cost_non_negative CHECK (cost_inr >= 0)
);

-- Proposed actions for the user (Next Steps); lives on after the run that created it.
CREATE TABLE action_item (
    id                 bigint GENERATED ALWAYS AS IDENTITY,
    action_id          varchar(16)  NOT NULL,
    run_id             bigint,
    due_date           date,
    company            varchar(200),
    contact            varchar(200),
    action             text         NOT NULL,
    channel            varchar(30),
    draft              text,
    evidence           text,
    status             varchar(20)  NOT NULL DEFAULT 'PROPOSED',
    status_changed_at  timestamptz,
    verified_by        varchar(50),
    created_at         timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT pk_action_item PRIMARY KEY (id),
    CONSTRAINT uq_action_item_action_id UNIQUE (action_id),
    CONSTRAINT fk_action_item_run FOREIGN KEY (run_id) REFERENCES daily_run (id) ON DELETE SET NULL,
    CONSTRAINT ck_action_item_action_id_format CHECK (action_id ~ '^[0-9]{4}-[0-9]+$'),
    CONSTRAINT ck_action_item_status CHECK (status IN ('PROPOSED', 'APPROVED', 'SENT', 'DONE', 'POSTPONED', 'SKIPPED', 'OVERTAKEN', 'STALE'))
);

-- Dashboard's main query: open actions by due date.
CREATE INDEX ix_action_item_status_due ON action_item (status, due_date);

-- One row per LLM call: the source for the cost meter, budget checks and cost per JD.
CREATE TABLE llm_cost_ledger (
    id             bigint GENERATED ALWAYS AS IDENTITY,
    run_id         bigint,
    step_id        bigint,
    provider       varchar(30)   NOT NULL,
    model          varchar(100)  NOT NULL,
    role           varchar(20),
    input_tokens   integer       NOT NULL,
    output_tokens  integer       NOT NULL,
    cost_inr       numeric(12,6) NOT NULL,
    jd_id          varchar(100),
    created_at     timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT pk_llm_cost_ledger PRIMARY KEY (id),
    CONSTRAINT fk_llm_cost_ledger_run FOREIGN KEY (run_id) REFERENCES daily_run (id) ON DELETE SET NULL,
    CONSTRAINT fk_llm_cost_ledger_step FOREIGN KEY (step_id) REFERENCES run_step (id) ON DELETE SET NULL,
    CONSTRAINT ck_llm_cost_ledger_role CHECK (role IS NULL OR role IN ('FAST', 'SMART', 'JUDGE', 'EMBED')),
    CONSTRAINT ck_llm_cost_ledger_tokens CHECK (input_tokens >= 0 AND output_tokens >= 0),
    CONSTRAINT ck_llm_cost_ledger_cost CHECK (cost_inr >= 0)
);

-- Budget checks sum spend since the start of the day or month.
CREATE INDEX ix_llm_cost_ledger_created_at ON llm_cost_ledger (created_at);

-- Spend limits enforced by the LLM gateway: alert at alert_pct, refuse calls at 100% when hard_stop.
CREATE TABLE budget (
    scope      varchar(10)   NOT NULL,
    limit_inr  numeric(10,2) NOT NULL,
    alert_pct  smallint      NOT NULL DEFAULT 80,
    hard_stop  boolean       NOT NULL DEFAULT true,
    CONSTRAINT pk_budget PRIMARY KEY (scope),
    CONSTRAINT ck_budget_scope CHECK (scope IN ('DAILY', 'MONTHLY')),
    CONSTRAINT ck_budget_limit_positive CHECK (limit_inr > 0),
    CONSTRAINT ck_budget_alert_pct CHECK (alert_pct BETWEEN 1 AND 100)
);

INSERT INTO budget (scope, limit_inr, alert_pct, hard_stop) VALUES
    ('DAILY',   50.00,  80, true),
    ('MONTHLY', 1000.00, 80, true);