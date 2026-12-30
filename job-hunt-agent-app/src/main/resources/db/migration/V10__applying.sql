-- V10: applying to the ticked jobs.

-- Searching and applying share the rule that nobody works on a portal twice at once.
ALTER TABLE portal_run ADD COLUMN purpose varchar(20) NOT NULL DEFAULT 'SEARCH';
ALTER TABLE portal_run ADD CONSTRAINT ck_portal_run_purpose CHECK (purpose IN ('SEARCH', 'APPLY'));

-- Why the agent left a ticked job to the user, such as a question it has no answer for.
ALTER TABLE job_posting ADD COLUMN manual_reason text;
