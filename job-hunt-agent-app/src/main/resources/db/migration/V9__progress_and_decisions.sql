-- V9: what a search is doing right now, and what the user decided about a job.

-- Job pages this search will open; jobs_read counts towards it.
ALTER TABLE portal_run ADD COLUMN jobs_to_read integer NOT NULL DEFAULT 0;
-- A sentence for the user. During a pause, activity_until is its end.
ALTER TABLE portal_run ADD COLUMN activity text;
ALTER TABLE portal_run ADD COLUMN activity_until timestamptz;

-- Null: not decided.
ALTER TABLE job_posting ADD COLUMN decision varchar(20);
ALTER TABLE job_posting ADD CONSTRAINT ck_job_posting_decision CHECK (decision IN ('CHOSEN', 'REJECTED'));
