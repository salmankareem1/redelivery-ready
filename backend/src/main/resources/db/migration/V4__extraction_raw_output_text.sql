-- V4: keep the AI's raw output exactly as returned.
-- V3 made raw_output JSONB, which rejects output that isn't valid JSON (so a broken answer couldn't be kept
-- for the audit) and normalises the JSON it does store. Plain text keeps every answer byte for byte.
ALTER TABLE extraction
    ALTER COLUMN raw_output TYPE TEXT USING raw_output::text;
