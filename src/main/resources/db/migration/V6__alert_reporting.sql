-- ---------------------------------------------------------------------------
-- What the operations check has already reported, kept in the database so a
-- restart doesn't report it all again and a failed send is tried again.
-- Null means not reported yet.
-- ---------------------------------------------------------------------------

ALTER TABLE breaks              ADD COLUMN ageing_reported_at  TIMESTAMP;
ALTER TABLE reconciliation_runs ADD COLUMN failure_reported_at TIMESTAMP;

-- Runs that failed before this change are old news: don't report them all now.
UPDATE reconciliation_runs SET failure_reported_at = COALESCE(completed_at, started_at) WHERE status = 'FAILED';
