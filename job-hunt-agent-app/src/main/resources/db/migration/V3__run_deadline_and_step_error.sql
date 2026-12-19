-- V3: time limit for runs, and the reason and attempt number of each step.

-- A run still RUNNING after deadline_at is dead: stopped, crashed or asleep. Resuming a run
-- sets a new deadline, so the value also tells the current attempt from an older one.
ALTER TABLE daily_run ADD COLUMN deadline_at timestamptz;
UPDATE daily_run SET deadline_at = started_at + interval '30 minutes';
ALTER TABLE daily_run ALTER COLUMN deadline_at SET NOT NULL;
ALTER TABLE daily_run ADD CONSTRAINT ck_daily_run_deadline_after_start CHECK (deadline_at > started_at);

ALTER TABLE run_step ADD COLUMN error_message text;
ALTER TABLE run_step ADD COLUMN attempt smallint NOT NULL DEFAULT 1;
ALTER TABLE run_step ADD CONSTRAINT ck_run_step_attempt_positive CHECK (attempt >= 1);
