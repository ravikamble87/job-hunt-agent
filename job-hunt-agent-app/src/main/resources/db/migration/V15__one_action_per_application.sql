-- What the user decided about a job is an action now, so that there is one place that says what may be sent.

ALTER TABLE action ADD COLUMN fingerprint text;
ALTER TABLE action ADD CONSTRAINT ck_action_fingerprint CHECK ((type = 'APPLY') = (fingerprint IS NOT NULL));
-- The same job on two portals is one application.
CREATE UNIQUE INDEX uq_action_fingerprint ON action (fingerprint) WHERE type = 'APPLY';

-- Every change of the status, whoever makes it.
CREATE FUNCTION write_action_history() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' OR NEW.status <> OLD.status THEN
        INSERT INTO action_history (action_id, status, note, at) VALUES (NEW.id, NEW.status, NEW.result, NEW.updated_at);
    END IF;
    RETURN NULL;
END $$;
CREATE TRIGGER tr_action_history AFTER INSERT OR UPDATE OF status ON action FOR EACH ROW EXECUTE FUNCTION write_action_history();

-- A tick used to be sent only after a click on "Apply". An approved action is sent by the next run as well, so
-- earlier ticks have to be approved once more.
INSERT INTO action (type, status, fingerprint, result, created_at, updated_at)
SELECT DISTINCT ON (fingerprint) 'APPLY',
    CASE WHEN decision = 'REJECTED' THEN 'REJECTED' WHEN manual_reason IS NOT NULL THEN 'FAILED' ELSE 'PROPOSED' END,
    fingerprint, manual_reason, now(), now()
FROM job_posting WHERE decision IS NOT NULL ORDER BY fingerprint, decision DESC, id;

INSERT INTO action_job (action_id, job_id, kind)
SELECT DISTINCT ON (a.id) a.id, p.id, 'APPLY'
FROM action a JOIN job_posting p ON p.fingerprint = a.fingerprint AND p.decision IS NOT NULL
WHERE a.type = 'APPLY' ORDER BY a.id, p.decision DESC, p.id;

ALTER TABLE job_posting DROP COLUMN decision;
ALTER TABLE job_posting DROP COLUMN manual_reason;
