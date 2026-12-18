-- V2: target companies and the hiring signals observed for them.
-- Columns follow the outputs of Accelerators 1 (targeting), 2 (deep research) and 9 (remote).

-- One row per company. Scores and bucket hold the latest assessment; a new run overwrites them.
CREATE TABLE company (
    id                  bigint GENERATED ALWAYS AS IDENTITY,
    name                varchar(200) NOT NULL,
    segment             varchar(200),
    city                varchar(100),
    remote_model        varchar(20),
    bucket              varchar(20),
    hidden_gem          boolean      NOT NULL DEFAULT false,
    signal_score        numeric(3,1),
    opportunity_score   numeric(3,1),
    hiring_probability  numeric(3,1),
    hiring_timeline     varchar(100),
    status              varchar(20)  NOT NULL DEFAULT 'TARGET',
    careers_url         text,
    ats_type            varchar(30),
    source              varchar(20)  NOT NULL,
    notes               text,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT pk_company PRIMARY KEY (id),
    CONSTRAINT ck_company_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_company_remote_model CHECK (remote_model IN ('REMOTE_FIRST', 'FULLY_DISTRIBUTED', 'REMOTE_FRIENDLY', 'HYBRID_FRIENDLY')),
    CONSTRAINT ck_company_bucket CHECK (bucket IN ('TARGET_IMMEDIATELY', 'MONITOR_CLOSELY', 'EARLY_SIGNAL')),
    CONSTRAINT ck_company_status CHECK (status IN ('TARGET', 'PAUSED', 'EXCLUDED')),
    CONSTRAINT ck_company_source CHECK (source IN ('ACCELERATOR_1', 'ACCELERATOR_9', 'TRACKER_IMPORT', 'MANUAL')),
    CONSTRAINT ck_company_signal_score CHECK (signal_score BETWEEN 1 AND 10),
    CONSTRAINT ck_company_opportunity_score CHECK (opportunity_score BETWEEN 1 AND 10),
    CONSTRAINT ck_company_hiring_probability CHECK (hiring_probability BETWEEN 1 AND 10)
);

-- Names are unique regardless of case; an expression needs an index, not a constraint.
CREATE UNIQUE INDEX uq_company_name_lower ON company (lower(name));

-- One row per observed signal, categorised by S.M.A.R.T; signals accumulate across runs.
CREATE TABLE company_signal (
    id              bigint GENERATED ALWAYS AS IDENTITY,
    company_id      bigint      NOT NULL,
    observed_on     date,
    smart_category  varchar(1)  NOT NULL,
    description     text        NOT NULL,
    source_url      text,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_company_signal PRIMARY KEY (id),
    CONSTRAINT fk_company_signal_company FOREIGN KEY (company_id) REFERENCES company (id) ON DELETE CASCADE,
    CONSTRAINT ck_company_signal_smart_category CHECK (smart_category IN ('S', 'M', 'A', 'R', 'T'))
);

-- Makes re-imports idempotent. Hashed because long text can exceed the btree entry limit.
-- Also serves lookups by company_id, its leading column.
CREATE UNIQUE INDEX uq_company_signal_description ON company_signal (company_id, smart_category, md5(description));
