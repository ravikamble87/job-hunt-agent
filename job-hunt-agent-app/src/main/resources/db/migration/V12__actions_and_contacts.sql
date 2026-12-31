-- V12: what the agents find outside of the job portals, and the actions the user decides on.

-- Never used: the actions below replace it.
DROP TABLE action_item;

-- Jobs now also come from LinkedIn posts and from target companies.
ALTER TABLE job_posting ADD COLUMN source varchar(20) NOT NULL DEFAULT 'PORTAL';
ALTER TABLE job_posting ADD CONSTRAINT ck_job_posting_source CHECK (source IN ('PORTAL', 'LINKEDIN_POST', 'TARGET_COMPANY'));
ALTER TABLE job_posting ADD COLUMN work_mode varchar(20);
ALTER TABLE job_posting ADD CONSTRAINT ck_job_posting_work_mode CHECK (work_mode IN ('REMOTE', 'HYBRID', 'ONSITE'));
ALTER TABLE job_posting ADD COLUMN run_id bigint;
ALTER TABLE job_posting ADD CONSTRAINT fk_job_posting_run FOREIGN KEY (run_id) REFERENCES daily_run (id) ON DELETE SET NULL;
-- Hidden from the screen, but still known, so that the same job is never proposed again.
ALTER TABLE job_posting ADD COLUMN archived_at timestamptz;

ALTER TABLE company DROP CONSTRAINT ck_company_source;
ALTER TABLE company ADD CONSTRAINT ck_company_source
    CHECK (source IN ('ACCELERATOR_0', 'ACCELERATOR_1', 'ACCELERATOR_9', 'TRACKER_IMPORT', 'MANUAL'));
ALTER TABLE company ADD COLUMN linkedin_checked_at timestamptz;

-- The texts of the tracker sheets about a company, one row per company.
CREATE TABLE company_research (
    company_id            bigint      NOT NULL,
    other_signals         text,
    signal_recency        text,
    likely_hiring_need    text,
    role_1                text,
    role_2                text,
    role_3                text,
    core_problem          text,
    business_pain         text,
    seniority             text,
    fit_score             smallint,
    fit_notes             text,
    whats_happening       text,
    why_now               text,
    signals_to_hiring     text,
    problems_capabilities text,
    hiring_outlook        text,
    roles_outlook         text,
    who_to_approach       text,
    outreach_angles       text,
    red_flags             text,
    sources               text,
    updated_at            timestamptz NOT NULL,
    CONSTRAINT pk_company_research PRIMARY KEY (company_id),
    CONSTRAINT fk_company_research_company FOREIGN KEY (company_id) REFERENCES company (id) ON DELETE CASCADE,
    CONSTRAINT ck_company_research_fit_score CHECK (fit_score BETWEEN 1 AND 5)
);

CREATE TABLE contact (
    id                 bigint GENERATED ALWAYS AS IDENTITY,
    name               varchar(200) NOT NULL,
    role               varchar(300),
    department         varchar(200),
    company            varchar(200) NOT NULL,
    linkedin_url       text,
    email              varchar(320),
    source             varchar(20)  NOT NULL,
    verified           boolean      NOT NULL DEFAULT false,
    mutual_connections text,
    common_ground      text,
    connected          boolean,
    notes              text,
    -- Set after a "no": nobody writes to this person again.
    do_not_contact_at  timestamptz,
    created_at         timestamptz  NOT NULL,
    updated_at         timestamptz  NOT NULL,
    CONSTRAINT pk_contact PRIMARY KEY (id),
    CONSTRAINT ck_contact_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT ck_contact_source CHECK (source IN ('LINKEDIN_POST', 'LINKEDIN_SEARCH', 'RESEARCH', 'MANUAL')),
    CONSTRAINT uq_contact_linkedin_url UNIQUE (linkedin_url)
);
CREATE UNIQUE INDEX uq_contact_email_lower ON contact (lower(email));
CREATE INDEX ix_contact_company_lower ON contact (lower(company));

CREATE TABLE linkedin_post (
    id            bigint GENERATED ALWAYS AS IDENTITY,
    post_url      text         NOT NULL,
    author        varchar(200) NOT NULL,
    author_role   varchar(300),
    author_url    text,
    company       varchar(200),
    role          varchar(300),
    stack         text,
    location      varchar(300),
    how_to_apply  text,
    content       text         NOT NULL,
    -- Null for a post that was looked at and is no hiring post; it is not read again.
    job_id        bigint,
    contact_id    bigint,
    run_id        bigint,
    created_at    timestamptz  NOT NULL,
    CONSTRAINT pk_linkedin_post PRIMARY KEY (id),
    CONSTRAINT uq_linkedin_post_post_url UNIQUE (post_url),
    CONSTRAINT fk_linkedin_post_job FOREIGN KEY (job_id) REFERENCES job_posting (id) ON DELETE SET NULL,
    CONSTRAINT fk_linkedin_post_contact FOREIGN KEY (contact_id) REFERENCES contact (id),
    CONSTRAINT fk_linkedin_post_run FOREIGN KEY (run_id) REFERENCES daily_run (id) ON DELETE SET NULL
);

CREATE TABLE action (
    id              bigint GENERATED ALWAYS AS IDENTITY,
    type            varchar(20) NOT NULL,
    status          varchar(20) NOT NULL DEFAULT 'PROPOSED',
    contact_id      bigint,
    run_id          bigint,
    subject         text,
    draft_text      text,
    -- What the verifier did not like, for the user. Null if all is well.
    warning         text,
    -- How it went, or why it is waiting; for the user.
    result          text,
    reply           varchar(20),
    reply_summary   text,
    replied_at      timestamptz,
    interview_on    date,
    next_step       text,
    notes           text,
    created_at      timestamptz NOT NULL,
    updated_at      timestamptz NOT NULL,
    sent_at         timestamptz,
    archived_at     timestamptz,
    CONSTRAINT pk_action PRIMARY KEY (id),
    CONSTRAINT fk_action_contact FOREIGN KEY (contact_id) REFERENCES contact (id),
    CONSTRAINT fk_action_run FOREIGN KEY (run_id) REFERENCES daily_run (id) ON DELETE SET NULL,
    CONSTRAINT ck_action_type CHECK (type IN ('APPLY', 'LINKEDIN_INVITE', 'LINKEDIN_MESSAGE', 'EMAIL')),
    CONSTRAINT ck_action_status CHECK (status IN ('PROPOSED', 'APPROVED', 'SENDING', 'SENT', 'DONE', 'FAILED', 'REJECTED', 'CLOSED')),
    CONSTRAINT ck_action_reply CHECK (reply IN ('INTERESTED', 'NOT_INTERESTED', 'OTHER')),
    CONSTRAINT ck_action_contact CHECK ((type = 'APPLY') = (contact_id IS NULL)),
    CONSTRAINT ck_action_draft CHECK (type = 'APPLY' OR draft_text IS NOT NULL),
    -- Only something that was finished or turned down may disappear from the screen.
    CONSTRAINT ck_action_archived CHECK (archived_at IS NULL OR status IN ('DONE', 'REJECTED', 'CLOSED', 'FAILED'))
);
CREATE INDEX ix_action_status ON action (status) WHERE archived_at IS NULL;

-- The jobs an action is about. A message can be about several.
CREATE TABLE action_job (
    action_id  bigint      NOT NULL,
    job_id     bigint      NOT NULL,
    kind       varchar(10) NOT NULL,
    CONSTRAINT pk_action_job PRIMARY KEY (action_id, job_id),
    CONSTRAINT fk_action_job_action FOREIGN KEY (action_id) REFERENCES action (id),
    CONSTRAINT fk_action_job_job FOREIGN KEY (job_id) REFERENCES job_posting (id),
    CONSTRAINT ck_action_job_kind CHECK (kind IN ('APPLY', 'OUTREACH')),
    -- One application and one contact per job, and so never two messages about the same job.
    CONSTRAINT uq_action_job_job_kind UNIQUE (job_id, kind)
);

CREATE TABLE action_history (
    id         bigint GENERATED ALWAYS AS IDENTITY,
    action_id  bigint      NOT NULL,
    status     varchar(20) NOT NULL,
    note       text,
    at         timestamptz NOT NULL,
    CONSTRAINT pk_action_history PRIMARY KEY (id),
    CONSTRAINT ck_action_history_status CHECK (status IN ('PROPOSED', 'APPROVED', 'SENDING', 'SENT', 'DONE', 'FAILED', 'REJECTED', 'CLOSED')),
    CONSTRAINT fk_action_history_action FOREIGN KEY (action_id) REFERENCES action (id)
);
CREATE INDEX ix_action_history_action ON action_history (action_id, id);

-- What the verifier said about each piece of work, also about work that was done again.
CREATE TABLE verification (
    id              bigint GENERATED ALWAYS AS IDENTITY,
    -- What it is about, such as job:12. The ledger uses the same words.
    subject         varchar(80)  NOT NULL,
    agent           varchar(40)  NOT NULL,
    task_type       varchar(20),
    producer_model  varchar(140),
    verifier_model  varchar(140),
    verdict         varchar(20)  NOT NULL,
    problems        jsonb        NOT NULL,
    created_at      timestamptz  NOT NULL,
    CONSTRAINT pk_verification PRIMARY KEY (id),
    CONSTRAINT ck_verification_task_type CHECK (task_type IN ('SCORE', 'EXTRACT', 'RESEARCH', 'DRAFT', 'VERIFY')),
    CONSTRAINT ck_verification_verdict CHECK (verdict IN ('PASSED', 'FAILED', 'RULES_ONLY')),
    CONSTRAINT ck_verification_other_model CHECK (verifier_model IS DISTINCT FROM producer_model OR verifier_model IS NULL)
);
CREATE INDEX ix_verification_subject ON verification (subject, id);
CREATE INDEX ix_verification_producer ON verification (task_type, producer_model);

-- Closed things are archived and people are kept, always. The database says so too.
CREATE FUNCTION refuse_delete() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'rows of % are archived, never deleted', TG_TABLE_NAME;
END $$;
CREATE TRIGGER tr_contact_no_delete BEFORE DELETE ON contact FOR EACH ROW EXECUTE FUNCTION refuse_delete();
CREATE TRIGGER tr_action_no_delete BEFORE DELETE ON action FOR EACH ROW EXECUTE FUNCTION refuse_delete();
