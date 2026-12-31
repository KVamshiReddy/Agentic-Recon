-- ---------------------------------------------------------------------------
-- When a serious break (critical, or one side missing) was reported after the
-- run that found it. Null means not reported yet. See V6 for the other alerts.
-- ---------------------------------------------------------------------------

ALTER TABLE breaks ADD COLUMN serious_reported_at TIMESTAMP;

-- Breaks found before this change are old news: don't report them all now.
UPDATE breaks SET serious_reported_at = detected_at;
