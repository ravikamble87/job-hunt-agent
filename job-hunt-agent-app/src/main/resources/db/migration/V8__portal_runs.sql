-- V8: searches on the portals. They run beside the daily run, which has a time limit, so they
-- have their own journal.

CREATE TABLE portal_run (
    id           bigint GENERATED ALWAYS AS IDENTITY,
    portal       varchar(40) NOT NULL,
    status       varchar(20) NOT NULL,
    -- For the user: why it stopped, or what came out.
    message      text,
    jobs_found   integer     NOT NULL DEFAULT 0,
    jobs_new     integer     NOT NULL DEFAULT 0,
    jobs_read    integer     NOT NULL DEFAULT 0,
    started_at   timestamptz NOT NULL,
    finished_at  timestamptz,
    CONSTRAINT pk_portal_run PRIMARY KEY (id),
    CONSTRAINT ck_portal_run_status CHECK (status IN ('RUNNING', 'DONE', 'STOPPED', 'FAILED')),
    CONSTRAINT ck_portal_run_finished CHECK ((status = 'RUNNING') = (finished_at IS NULL))
);

-- The guarantee that nobody works on a portal twice at the same time.
CREATE UNIQUE INDEX uq_portal_run_running ON portal_run (portal) WHERE status = 'RUNNING';

CREATE TABLE portal_run_event (
    id             bigint GENERATED ALWAYS AS IDENTITY,
    portal_run_id  bigint      NOT NULL,
    at             timestamptz NOT NULL,
    kind           varchar(20) NOT NULL,
    message        text        NOT NULL,
    detail         jsonb,
    CONSTRAINT pk_portal_run_event PRIMARY KEY (id),
    CONSTRAINT fk_portal_run_event_run FOREIGN KEY (portal_run_id) REFERENCES portal_run (id) ON DELETE CASCADE,
    CONSTRAINT ck_portal_run_event_kind CHECK (kind IN ('RUN_STARTED', 'STEP_STARTED', 'SAY', 'PROMPT', 'MODEL_REPLY', 'TOOL_CALL', 'CHECK', 'STEP_FINISHED', 'RUN_FINISHED', 'PROBLEM'))
);
CREATE INDEX ix_portal_run_event_run ON portal_run_event (portal_run_id, id);

-- Null: only seen in a list of results, so description and way to apply are not known yet.
ALTER TABLE job_posting ADD COLUMN details_read_at timestamptz;
-- True: on the portal, by apply_method. False: only on another site. Null: not known.
ALTER TABLE job_posting ADD COLUMN apply_here boolean;
