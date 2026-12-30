-- V7: how well a posting fits, and why.

-- As the portal writes it, such as "12-18 Yrs".
ALTER TABLE job_posting ADD COLUMN experience varchar(100);

ALTER TABLE job_posting ADD COLUMN score smallint;
ALTER TABLE job_posting ADD COLUMN score_reasons jsonb;
ALTER TABLE job_posting ADD COLUMN scored_by varchar(20);
ALTER TABLE job_posting ADD CONSTRAINT ck_job_posting_score CHECK (score BETWEEN 0 AND 10);
ALTER TABLE job_posting ADD CONSTRAINT ck_job_posting_scored_by CHECK (scored_by IN ('RULES', 'MODEL'));
-- All three or none: a score without its reasons cannot be explained to the user.
ALTER TABLE job_posting ADD CONSTRAINT ck_job_posting_score_complete
    CHECK (num_nonnulls(score, score_reasons, scored_by) IN (0, 3));
