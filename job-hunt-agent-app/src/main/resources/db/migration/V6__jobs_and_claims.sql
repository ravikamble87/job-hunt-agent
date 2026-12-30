-- V6: jobs found on portals, the claim that lets each be applied to only once, and the
-- counters behind the daily caps.

-- One row per posting on a portal. The same job on two portals is two rows with one fingerprint.
CREATE TABLE job_posting (
    id             bigint GENERATED ALWAYS AS IDENTITY,
    portal         varchar(40)  NOT NULL,
    external_id    varchar(200) NOT NULL,
    url            text         NOT NULL,
    title          varchar(300) NOT NULL,
    company        varchar(200) NOT NULL,
    location       varchar(300),
    description    text,
    poster_type    varchar(20)  NOT NULL DEFAULT 'UNKNOWN',
    -- Null: the portal only links to another site, so the user has to apply there.
    apply_method   varchar(20),
    fingerprint    text         NOT NULL,
    first_seen_at  timestamptz  NOT NULL DEFAULT now(),
    last_seen_at   timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT pk_job_posting PRIMARY KEY (id),
    CONSTRAINT uq_job_posting_portal_external_id UNIQUE (portal, external_id),
    CONSTRAINT ck_job_posting_poster_type CHECK (poster_type IN ('COMPANY', 'RECRUITER', 'AGENCY', 'UNKNOWN')),
    CONSTRAINT ck_job_posting_apply_method CHECK (apply_method IN ('BULK', 'QUICK', 'EASY_APPLY', 'ONE_BY_ONE'))
);

-- Finds the same job on the other portals.
CREATE INDEX ix_job_posting_fingerprint ON job_posting (fingerprint);

-- The UNIQUE fingerprint is the guarantee against applying twice, across portals and days.
CREATE TABLE application_claim (
    id           bigint GENERATED ALWAYS AS IDENTITY,
    fingerprint  text        NOT NULL,
    portal       varchar(40) NOT NULL,
    -- Null for applications from before the app, whose posting was never stored.
    job_id       bigint,
    claimed_on   date        NOT NULL,
    status       varchar(20) NOT NULL,
    applied_by   varchar(20) NOT NULL,
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_application_claim PRIMARY KEY (id),
    CONSTRAINT uq_application_claim_fingerprint UNIQUE (fingerprint),
    -- No cascade: deleting a posting must not make its job look new again.
    CONSTRAINT fk_application_claim_job FOREIGN KEY (job_id) REFERENCES job_posting (id) ON DELETE SET NULL,
    CONSTRAINT ck_application_claim_status CHECK (status IN ('RESERVED', 'APPLIED', 'UNCONFIRMED')),
    CONSTRAINT ck_application_claim_applied_by CHECK (applied_by IN ('AGENT', 'USER', 'IMPORT'))
);

-- One row per Indian calendar day and counter, such as apply:naukri or apply:total.
CREATE TABLE daily_counter (
    day   date        NOT NULL,
    name  varchar(60) NOT NULL,
    used  integer     NOT NULL,
    CONSTRAINT pk_daily_counter PRIMARY KEY (day, name),
    CONSTRAINT ck_daily_counter_used CHECK (used >= 0)
);
