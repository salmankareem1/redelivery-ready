-- V2: LLP data model (Day 3).
-- All data is synthetic. No real lessor, lessee, airline, engine, part or serial number.
-- Design notes: docs/data-model-research.md
--
-- Principle: values read from documents are stored exactly as stated, even when wrong.
-- Constraints only guard structure (enum values, keys, our own fields).
-- Wrong arithmetic, duplicates or missing values are flagged later by the rules engine, not rejected here.

-- ---------------------------------------------------------------------------
-- 1. aircraft: rename aircraft_type -> model, add manufacturer, year, lease start
-- ---------------------------------------------------------------------------
ALTER TABLE aircraft RENAME COLUMN aircraft_type TO model;

ALTER TABLE aircraft
    ADD COLUMN manufacturer        VARCHAR(60),
    ADD COLUMN year_of_manufacture SMALLINT,
    ADD COLUMN lease_start_date    DATE;

UPDATE aircraft SET manufacturer = 'Airbus', year_of_manufacture = 2013, lease_start_date = '2015-07-01' WHERE msn = '9001';
UPDATE aircraft SET manufacturer = 'Airbus', year_of_manufacture = 2014, lease_start_date = '2015-10-01' WHERE msn = '9002';
UPDATE aircraft SET manufacturer = 'Airbus', year_of_manufacture = 2016, lease_start_date = '2018-02-01' WHERE msn = '9003';

ALTER TABLE aircraft
    ALTER COLUMN manufacturer        SET NOT NULL,
    ALTER COLUMN year_of_manufacture SET NOT NULL,
    ALTER COLUMN lease_start_date    SET NOT NULL;

-- ---------------------------------------------------------------------------
-- 2. asset: an engine, landing gear leg or APU. Off-wing assets have no aircraft and no position.
-- ---------------------------------------------------------------------------
CREATE TABLE asset (
    id                  BIGSERIAL    PRIMARY KEY,
    aircraft_id         BIGINT       REFERENCES aircraft (id),
    asset_type          VARCHAR(20)  NOT NULL,
    position            VARCHAR(10),
    manufacturer        VARCHAR(60)  NOT NULL,
    model               VARCHAR(60)  NOT NULL,
    thrust_rating       VARCHAR(20),              -- latest known; the rating at a given date is on llp_status_sheet
    serial_number       VARCHAR(40)  NOT NULL,
    year_of_manufacture SMALLINT,
    CONSTRAINT ck_asset_type     CHECK (asset_type IN ('ENGINE', 'LANDING_GEAR', 'APU')),
    CONSTRAINT ck_asset_position CHECK (
        position IS NULL
        OR (asset_type = 'ENGINE'       AND position IN ('ENG1', 'ENG2'))
        OR (asset_type = 'LANDING_GEAR' AND position IN ('NLG', 'MLG_LH', 'MLG_RH'))
        OR (asset_type = 'APU'          AND position = 'APU')),
    CONSTRAINT ck_asset_on_wing  CHECK ((aircraft_id IS NULL) = (position IS NULL)),
    CONSTRAINT uq_asset_serial   UNIQUE (asset_type, serial_number),
    CONSTRAINT uq_asset_position UNIQUE (aircraft_id, position)   -- also serves as the index on aircraft_id
);

-- ---------------------------------------------------------------------------
-- 3. document: an uploaded file and the state of reading it
-- ---------------------------------------------------------------------------
CREATE TABLE document (
    id             BIGSERIAL    PRIMARY KEY,
    asset_id       BIGINT       NOT NULL REFERENCES asset (id),
    document_type  VARCHAR(30)  NOT NULL,
    file_name      VARCHAR(255) NOT NULL,
    content_type   VARCHAR(100),
    sha256         VARCHAR(64)  NOT NULL,
    storage_path   VARCHAR(500) NOT NULL,
    uploaded_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    reading_status VARCHAR(20)  NOT NULL DEFAULT 'UPLOADED',
    error_message  TEXT,
    CONSTRAINT ck_document_type   CHECK (document_type IN ('LLP_STATUS_SHEET', 'DISK_SHEET', 'SHOP_VISIT_REPORT', 'RELEASE_CERTIFICATE')),
    CONSTRAINT ck_document_status CHECK (reading_status IN ('UPLOADED', 'READING', 'READ', 'FAILED'))
);
CREATE INDEX ix_document_asset  ON document (asset_id);
CREATE INDEX ix_document_sha256 ON document (sha256);   -- duplicate uploads are detected in code, not rejected

-- ---------------------------------------------------------------------------
-- 4. llp_status_sheet: one status sheet for one asset, as of a date.
--    document_id is optional: seed data and hand-entered statuses have no file.
--    asset_tsn / asset_csn / thrust_rating are as stated on the sheet, if stated.
-- ---------------------------------------------------------------------------
CREATE TABLE llp_status_sheet (
    id            BIGSERIAL     PRIMARY KEY,
    asset_id      BIGINT        NOT NULL REFERENCES asset (id),
    document_id   BIGINT        REFERENCES document (id),
    as_of_date    DATE          NOT NULL,
    sheet_kind    VARCHAR(20)   NOT NULL,
    asset_tsn     NUMERIC(10,2),
    asset_csn     INTEGER,
    thrust_rating VARCHAR(20),
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_sheet_kind CHECK (sheet_kind IN ('CURRENT', 'LAST_ACCEPTED'))
);
CREATE INDEX ix_sheet_asset    ON llp_status_sheet (asset_id);
CREATE INDEX ix_sheet_document ON llp_status_sheet (document_id);

-- ---------------------------------------------------------------------------
-- 5. llp_record: one LLP line on a status sheet, as stated.
--    part_number / serial_number may be missing on a bad sheet; that is a finding, not a rejection.
-- ---------------------------------------------------------------------------
CREATE TABLE llp_record (
    id                BIGSERIAL    PRIMARY KEY,
    status_sheet_id   BIGINT       NOT NULL REFERENCES llp_status_sheet (id),
    part_number       VARCHAR(60),
    serial_number     VARCHAR(60),
    description       VARCHAR(200),
    module            VARCHAR(40),
    remarks           TEXT,
    source_page       INTEGER,
    source_line       INTEGER,
    ai_confidence     NUMERIC(3,2),
    validation_status VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    validation_note   TEXT,
    CONSTRAINT ck_record_confidence CHECK (ai_confidence IS NULL OR ai_confidence BETWEEN 0 AND 1),
    CONSTRAINT ck_record_validation CHECK (validation_status IN ('PENDING', 'VALID', 'NEEDS_REVIEW'))
);
CREATE INDEX ix_record_sheet   ON llp_record (status_sheet_id);
CREATE INDEX ix_record_part_sn ON llp_record (part_number, serial_number);   -- matching parts across sheets

-- ---------------------------------------------------------------------------
-- 6. llp_limit: one life limit of one LLP line, in one unit, as stated.
--    A part can have several limits (e.g. cycles and calendar days).
--    Remaining life is calculated in Java; remaining_stated is only what the document says.
-- ---------------------------------------------------------------------------
CREATE TABLE llp_limit (
    id               BIGSERIAL     PRIMARY KEY,
    llp_record_id    BIGINT        NOT NULL REFERENCES llp_record (id),
    limit_unit       VARCHAR(20)   NOT NULL,
    limit_value      NUMERIC(12,2) NOT NULL,
    used_value       NUMERIC(12,2),
    remaining_stated NUMERIC(12,2),
    start_date       DATE,                         -- calendar limits only: when the clock started
    CONSTRAINT ck_limit_unit       CHECK (limit_unit IN ('CYCLES', 'HOURS', 'LANDINGS', 'CALENDAR_DAYS')),
    CONSTRAINT ck_limit_start_date CHECK (start_date IS NULL OR limit_unit = 'CALENDAR_DAYS'),
    CONSTRAINT uq_limit_unit       UNIQUE (llp_record_id, limit_unit)   -- also serves as the index on llp_record_id
);

-- ---------------------------------------------------------------------------
-- 7. finding: a discrepancy raised by a rule, and its human review.
--    fingerprint = hash of rule code + record ids, so re-running the rules never duplicates a finding.
-- ---------------------------------------------------------------------------
CREATE TABLE finding (
    id                     BIGSERIAL    PRIMARY KEY,
    aircraft_id            BIGINT       NOT NULL REFERENCES aircraft (id),
    asset_id               BIGINT       REFERENCES asset (id),
    current_llp_record_id  BIGINT       REFERENCES llp_record (id),
    accepted_llp_record_id BIGINT       REFERENCES llp_record (id),
    rule_code              VARCHAR(60)  NOT NULL,
    severity               VARCHAR(10)  NOT NULL,
    message                TEXT         NOT NULL,
    evidence               JSONB        NOT NULL DEFAULT '{}'::jsonb,
    fingerprint            VARCHAR(64)  NOT NULL,
    status                 VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    reviewed_by            VARCHAR(100),
    reviewer_role          VARCHAR(50),
    reviewed_at            TIMESTAMPTZ,
    review_note            TEXT,
    CONSTRAINT ck_finding_severity CHECK (severity IN ('INFO', 'WARNING', 'CRITICAL')),
    CONSTRAINT ck_finding_status   CHECK (status IN ('OPEN', 'CONFIRMED', 'DISMISSED')),
    CONSTRAINT ck_finding_reviewed CHECK (status = 'OPEN' OR (reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)),
    CONSTRAINT uq_finding_fingerprint UNIQUE (fingerprint)
);
CREATE INDEX ix_finding_aircraft        ON finding (aircraft_id);
CREATE INDEX ix_finding_asset           ON finding (asset_id);
CREATE INDEX ix_finding_current_record  ON finding (current_llp_record_id);
CREATE INDEX ix_finding_accepted_record ON finding (accepted_llp_record_id);
CREATE INDEX ix_finding_status          ON finding (status);

-- ===========================================================================
-- SAMPLE DATA (synthetic)
-- 3 aircraft x 2 engines. Each engine: a LAST_ACCEPTED sheet (2025-06-30) and a CURRENT sheet (2026-11-30),
-- each with 5 LLPs and one CYCLES limit per LLP. Three discrepancies are planted at the end.
-- ===========================================================================

INSERT INTO asset (aircraft_id, asset_type, position, manufacturer, model, thrust_rating, serial_number, year_of_manufacture)
SELECT a.id, 'ENGINE', e.position, 'Demo Engine Works', 'DEMO-ENG-A', 'DEMO-27K', e.esn, e.yom
FROM (VALUES
        ('9001', 'ENG1', 'ESN-DEMO-001', 2013),
        ('9001', 'ENG2', 'ESN-DEMO-002', 2013),
        ('9002', 'ENG1', 'ESN-DEMO-003', 2014),
        ('9002', 'ENG2', 'ESN-DEMO-004', 2014),
        ('9003', 'ENG1', 'ESN-DEMO-005', 2016),
        ('9003', 'ENG2', 'ESN-DEMO-006', 2016)
     ) AS e (msn, position, esn, yom)
JOIN aircraft a ON a.msn = e.msn;

-- Engine totals per sheet. Cycles gained between sheets: 1450 (001, 002), 1380 (003, 004), 1250 (005, 006).
INSERT INTO llp_status_sheet (asset_id, as_of_date, sheet_kind, asset_tsn, asset_csn, thrust_rating)
SELECT s.id, v.as_of_date::date, v.sheet_kind, v.tsn, v.csn, 'DEMO-27K'
FROM (VALUES
        ('ESN-DEMO-001', 'LAST_ACCEPTED', '2025-06-30', 27120.50, 14200),
        ('ESN-DEMO-001', 'CURRENT',       '2026-11-30', 29890.25, 15650),
        ('ESN-DEMO-002', 'LAST_ACCEPTED', '2025-06-30', 26358.00, 13800),
        ('ESN-DEMO-002', 'CURRENT',       '2026-11-30', 29127.75, 15250),
        ('ESN-DEMO-003', 'LAST_ACCEPTED', '2025-06-30', 23111.00, 12100),
        ('ESN-DEMO-003', 'CURRENT',       '2026-11-30', 25746.80, 13480),
        ('ESN-DEMO-004', 'LAST_ACCEPTED', '2025-06-30', 24066.00, 12600),
        ('ESN-DEMO-004', 'CURRENT',       '2026-11-30', 26701.80, 13980),
        ('ESN-DEMO-005', 'LAST_ACCEPTED', '2025-06-30', 18718.00,  9800),
        ('ESN-DEMO-005', 'CURRENT',       '2026-11-30', 21105.50, 11050),
        ('ESN-DEMO-006', 'LAST_ACCEPTED', '2025-06-30', 19386.50, 10150),
        ('ESN-DEMO-006', 'CURRENT',       '2026-11-30', 21774.00, 11400)
     ) AS v (esn, sheet_kind, as_of_date, tsn, csn)
JOIN asset s ON s.serial_number = v.esn;

-- The 5 LLPs on every sheet. Fictional part numbers and limits.
-- csn_offset: cycles fewer than the engine, because the part was fitted at an earlier shop visit.
CREATE TEMPORARY TABLE seed_llp (
    seq INTEGER, module VARCHAR(40), description VARCHAR(200), part_number VARCHAR(60),
    life_limit INTEGER, csn_offset INTEGER
);
INSERT INTO seed_llp VALUES
    (1, 'FAN/LPC', 'Fan disk',            'DEMO-FAN-D1',  30000,    0),
    (2, 'HPC',     'HPC stage 1-2 spool', 'DEMO-HPC-S12', 20000, 8000),
    (3, 'HPT',     'HPT stage 1 disk',    'DEMO-HPT-D1',  20000, 8000),
    (4, 'LPT',     'LPT stage 1 disk',    'DEMO-LPT-D1',  25000,    0),
    (5, 'LPT',     'LPT shaft',           'DEMO-LPT-SH',  25000,    0);

-- Serial number pattern: SN-DEMO-<engine>-<seq>, e.g. SN-DEMO-001-3. Same part on both sheets of an engine.
INSERT INTO llp_record (status_sheet_id, part_number, serial_number, description, module, validation_status)
SELECT sh.id, p.part_number, 'SN-DEMO-' || right(s.serial_number, 3) || '-' || p.seq, p.description, p.module, 'VALID'
FROM llp_status_sheet sh
JOIN asset s ON s.id = sh.asset_id
CROSS JOIN seed_llp p;

INSERT INTO llp_limit (llp_record_id, limit_unit, limit_value, used_value, remaining_stated)
SELECT r.id, 'CYCLES', p.life_limit,
       sh.asset_csn - p.csn_offset,
       p.life_limit - (sh.asset_csn - p.csn_offset)
FROM llp_record r
JOIN llp_status_sheet sh ON sh.id = r.status_sheet_id
JOIN seed_llp p ON p.part_number = r.part_number;

DROP TABLE seed_llp;

-- ---------------------------------------------------------------------------
-- PLANTED DISCREPANCIES (for the rules engine to catch later)
-- ---------------------------------------------------------------------------

-- D1. Swapped part. ESN-DEMO-001 (MSN 9001, ENG1), CURRENT sheet: the HPT stage 1 disk now has a
--     different serial number, but its cycles carry on as if it were the same part and there is no
--     shop visit between the two sheets to explain a replacement.
UPDATE llp_record r
SET    serial_number = 'SN-DEMO-777-3'
FROM   llp_status_sheet sh, asset s
WHERE  sh.id = r.status_sheet_id AND s.id = sh.asset_id
  AND  s.serial_number = 'ESN-DEMO-001' AND sh.sheet_kind = 'CURRENT'
  AND  r.part_number = 'DEMO-HPT-D1';

-- D2. Stated remaining life does not add up. ESN-DEMO-004 (MSN 9002, ENG2), CURRENT sheet:
--     LPT stage 1 disk states 1,000 more cycles remaining than limit minus used.
UPDATE llp_limit l
SET    remaining_stated = l.remaining_stated + 1000
FROM   llp_record r, llp_status_sheet sh, asset s
WHERE  r.id = l.llp_record_id AND sh.id = r.status_sheet_id AND s.id = sh.asset_id
  AND  s.serial_number = 'ESN-DEMO-004' AND sh.sheet_kind = 'CURRENT'
  AND  r.part_number = 'DEMO-LPT-D1';

-- D3. LLP gained fewer cycles than its engine. ESN-DEMO-005 (MSN 9003, ENG1), CURRENT sheet:
--     the engine gained 1,250 cycles, the HPC stage 1-2 spool only 950. The line itself is
--     internally consistent (remaining = limit - used). Review-only: there can be legitimate reasons.
UPDATE llp_limit l
SET    used_value       = l.used_value - 300,
       remaining_stated = l.remaining_stated + 300
FROM   llp_record r, llp_status_sheet sh, asset s
WHERE  r.id = l.llp_record_id AND sh.id = r.status_sheet_id AND s.id = sh.asset_id
  AND  s.serial_number = 'ESN-DEMO-005' AND sh.sheet_kind = 'CURRENT'
  AND  r.part_number = 'DEMO-HPC-S12';
