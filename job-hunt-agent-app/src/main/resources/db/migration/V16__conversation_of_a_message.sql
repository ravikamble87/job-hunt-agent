-- V16: the conversation a sent e-mail belongs to, to find the reply. Its name comes from Gmail.
ALTER TABLE action ADD COLUMN conversation_id text;
-- For what was sent and has no reply yet.
CREATE INDEX ix_action_waiting ON action (sent_at) WHERE status = 'SENT';
