-- V3: document reading (Read stage).
-- 1. What the uploader says a document is (never decided by the AI), and its size.
-- 2. A review gate on status sheets: a sheet read by AI waits for a person before the rules use it.
-- 3. The extraction audit record: exactly what the AI proposed, kept unchanged and separate from what was accepted.

-- 1. document
ALTER TABLE document
    ADD COLUMN sheet_kind VARCHAR(20),   -- CURRENT or LAST_ACCEPTED, as stated by the uploader (LLP status sheets only)
    ADD COLUMN size_bytes BIGINT,
    ADD CONSTRAINT ck_document_sheet_kind CHECK (sheet_kind IS NULL OR sheet_kind IN ('CURRENT', 'LAST_ACCEPTED')),
    ADD CONSTRAINT ck_document_size CHECK (size_bytes IS NULL OR size_bytes > 0);

-- 2. llp_status_sheet review gate. Existing (seed) sheets were entered by hand, so they count as accepted.
ALTER TABLE llp_status_sheet
    ADD COLUMN review_status VARCHAR(20) NOT NULL DEFAULT 'ACCEPTED',
    ADD COLUMN reviewed_by   VARCHAR(255),
    ADD COLUMN reviewed_at   TIMESTAMPTZ,
    ADD COLUMN review_note   TEXT,
    ADD CONSTRAINT ck_sheet_review_status CHECK (review_status IN ('AWAITING_REVIEW', 'ACCEPTED', 'REJECTED'));

-- 3. extraction: one row per attempt to read a document with AI
CREATE TABLE extraction (
    id             BIGSERIAL    PRIMARY KEY,
    document_id    BIGINT       NOT NULL REFERENCES document (id),
    model          VARCHAR(60)  NOT NULL,
    effort         VARCHAR(10),
    prompt_version VARCHAR(40)  NOT NULL,
    status         VARCHAR(20)  NOT NULL DEFAULT 'RUNNING',
    raw_output     JSONB,                  -- the AI's structured output, unchanged
    stop_reason    VARCHAR(30),
    input_tokens   INTEGER,
    output_tokens  INTEGER,
    error_message  TEXT,
    started_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    finished_at    TIMESTAMPTZ,
    CONSTRAINT ck_extraction_status CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED')),
    CONSTRAINT ck_extraction_tokens CHECK ((input_tokens IS NULL OR input_tokens >= 0)
                                       AND (output_tokens IS NULL OR output_tokens >= 0))
);
CREATE INDEX ix_extraction_document ON extraction (document_id);

-- The sheet an extraction produced (null for seed sheets and failed extractions)
ALTER TABLE llp_status_sheet
    ADD COLUMN extraction_id BIGINT REFERENCES extraction (id);
CREATE INDEX ix_sheet_extraction ON llp_status_sheet (extraction_id);
