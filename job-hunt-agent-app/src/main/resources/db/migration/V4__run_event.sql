-- V4: the event journal, one row for everything worth showing while a run happens.

-- The last event number handed out for a run. Raising it locks the run's row until commit, so
-- events become visible in the order of their numbers and a reader asking for "everything
-- after n" cannot miss one that is committed late.
ALTER TABLE daily_run ADD COLUMN last_event_seq integer NOT NULL DEFAULT 0;

CREATE TABLE run_event (
    id       bigint GENERATED ALWAYS AS IDENTITY,
    run_id   bigint      NOT NULL,
    step_no  smallint,
    seq      integer     NOT NULL,
    at       timestamptz NOT NULL DEFAULT now(),
    kind     varchar(20) NOT NULL,
    message  text        NOT NULL,
    detail   jsonb,
    CONSTRAINT pk_run_event PRIMARY KEY (id),
    CONSTRAINT fk_run_event_run FOREIGN KEY (run_id) REFERENCES daily_run (id) ON DELETE CASCADE,
    -- Its index also serves the viewer's only query: the events of a run after a given seq.
    CONSTRAINT uq_run_event_run_seq UNIQUE (run_id, seq),
    CONSTRAINT ck_run_event_seq_positive CHECK (seq >= 1),
    CONSTRAINT ck_run_event_step_no CHECK (step_no BETWEEN 1 AND 8),
    CONSTRAINT ck_run_event_kind CHECK (kind IN ('RUN_STARTED', 'STEP_STARTED', 'SAY', 'PROMPT', 'MODEL_REPLY', 'TOOL_CALL', 'CHECK', 'STEP_FINISHED', 'RUN_FINISHED', 'PROBLEM'))
);
