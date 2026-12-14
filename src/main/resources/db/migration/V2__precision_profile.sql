-- ---------------------------------------------------------------------------
-- Configurable precision.
--
-- Until now the ledger was fixed at 8 decimal places and settlement at 2.
-- Different firms keep different precisions (a broker may keep 6dp, a crypto
-- venue 18dp, a whole-share clearer 0dp), so the precision now lives in a
-- reconciliation profile instead of in the column definitions.
--
-- Quantity columns are widened to NUMERIC(38, 18): wide enough for any profile.
-- The profile's scales are enforced in code when data is written.
-- ---------------------------------------------------------------------------
ALTER TABLE trade_records ALTER COLUMN shares   SET DATA TYPE NUMERIC(38, 18);
ALTER TABLE trade_records ALTER COLUMN price    SET DATA TYPE NUMERIC(38, 18);
ALTER TABLE trade_records ALTER COLUMN notional SET DATA TYPE NUMERIC(38, 18);

ALTER TABLE settlement_records ALTER COLUMN settled_shares SET DATA TYPE NUMERIC(38, 18);

ALTER TABLE breaks ALTER COLUMN internal_position   SET DATA TYPE NUMERIC(38, 18);
ALTER TABLE breaks ALTER COLUMN settlement_position SET DATA TYPE NUMERIC(38, 18);
ALTER TABLE breaks ALTER COLUMN difference          SET DATA TYPE NUMERIC(38, 18);

-- ---------------------------------------------------------------------------
-- The reconciliation profile: how precise each side is, how the counterparty
-- rounds, and the thresholds that grade a difference. One row, code DEFAULT,
-- for now. Seeded with the values the engine used before this migration.
-- ---------------------------------------------------------------------------
CREATE TABLE reconciliation_profiles (
    id                   BIGSERIAL       PRIMARY KEY,
    version              BIGINT          NOT NULL DEFAULT 0,
    code                 VARCHAR(50)     NOT NULL,
    name                 VARCHAR(200)    NOT NULL,
    ledger_scale         INT             NOT NULL,
    settlement_scale     INT             NOT NULL,
    settlement_rounding  VARCHAR(20)     NOT NULL,
    rounding_threshold   NUMERIC(38, 18) NOT NULL,
    critical_threshold   NUMERIC(38, 18) NOT NULL,
    auto_resolve_enabled BOOLEAN         NOT NULL,
    updated_at           TIMESTAMP       NOT NULL,
    updated_by           VARCHAR(100)    NOT NULL,
    CONSTRAINT uq_reconciliation_profiles_code UNIQUE (code),
    CONSTRAINT ck_profiles_ledger_scale     CHECK (ledger_scale BETWEEN 0 AND 18),
    CONSTRAINT ck_profiles_settlement_scale CHECK (settlement_scale BETWEEN 0 AND 18),
    CONSTRAINT ck_profiles_thresholds       CHECK (rounding_threshold > 0 AND rounding_threshold < critical_threshold)
);

INSERT INTO reconciliation_profiles
    (code, name, ledger_scale, settlement_scale, settlement_rounding,
     rounding_threshold, critical_threshold, auto_resolve_enabled, updated_at, updated_by)
VALUES
    ('DEFAULT', 'Default profile', 8, 2, 'HALF_UP',
     0.005, 0.1, TRUE, CURRENT_TIMESTAMP, 'system');

-- ---------------------------------------------------------------------------
-- Each run keeps a copy of the settings it used, so a run stays explainable
-- after the profile is changed. Null for runs made before this migration.
-- ---------------------------------------------------------------------------
ALTER TABLE reconciliation_runs ADD COLUMN profile_code       VARCHAR(50);
ALTER TABLE reconciliation_runs ADD COLUMN ledger_scale       INT;
ALTER TABLE reconciliation_runs ADD COLUMN settlement_scale   INT;
ALTER TABLE reconciliation_runs ADD COLUMN rounding_threshold NUMERIC(38, 18);
ALTER TABLE reconciliation_runs ADD COLUMN critical_threshold NUMERIC(38, 18);
