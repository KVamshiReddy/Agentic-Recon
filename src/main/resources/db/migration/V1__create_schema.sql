-- ---------------------------------------------------------------------------
-- Internal ledger: every fractional fill at full 8-decimal precision.
-- Reconciliation always works on one trade_date; the (trade_date, symbol)
-- index serves the per-day position sum. (On PostgreSQL this table would be
-- range-partitioned by trade_date; embedded H2 has no partitioning.)
-- ---------------------------------------------------------------------------
CREATE TABLE trade_records (
    id                BIGSERIAL      PRIMARY KEY,
    fill_id           VARCHAR(100)   NOT NULL,
    user_id           VARCHAR(100)   NOT NULL,
    symbol            VARCHAR(20)    NOT NULL,
    shares            NUMERIC(18, 8) NOT NULL,
    price             NUMERIC(18, 8) NOT NULL,
    notional          NUMERIC(18, 8) NOT NULL,
    trade_date        DATE           NOT NULL,
    created_at        TIMESTAMP      NOT NULL,
    CONSTRAINT uq_trade_records_fill UNIQUE (fill_id, trade_date)
);

CREATE INDEX idx_trade_records_date_symbol ON trade_records (trade_date, symbol);

-- ---------------------------------------------------------------------------
-- Settlement records: the clearing house view, rounded to 2dp.
-- Keyed by trade date; settlement_date is T+1 (next business day).
-- The precision gap against trade_records is the source of rounding breaks.
-- ---------------------------------------------------------------------------
CREATE TABLE settlement_records (
    id                BIGSERIAL      PRIMARY KEY,
    trade_date        DATE           NOT NULL,
    settlement_date   DATE           NOT NULL,
    symbol            VARCHAR(20)    NOT NULL,
    settled_shares    NUMERIC(18, 2) NOT NULL,
    source            VARCHAR(20)    NOT NULL,
    created_at        TIMESTAMP      NOT NULL,
    CONSTRAINT uq_settlement_records_symbol UNIQUE (trade_date, symbol),
    CONSTRAINT ck_settlement_records_shares CHECK (settled_shares >= 0)
);

-- ---------------------------------------------------------------------------
-- Reconciliation runs: one row per engine execution.
-- ---------------------------------------------------------------------------
CREATE TABLE reconciliation_runs (
    id                  BIGSERIAL     PRIMARY KEY,
    run_id              VARCHAR(100)  NOT NULL,
    trade_date          DATE          NOT NULL,
    settlement_date     DATE          NOT NULL,
    status              VARCHAR(20)   NOT NULL,
    symbols_compared    INT,
    breaks_detected     INT,
    rounding_breaks     INT,
    tolerance_breaks    INT,
    critical_breaks     INT,
    missing_breaks      INT,
    auto_resolved       INT,
    superseded          INT,
    started_at          TIMESTAMP     NOT NULL,
    completed_at        TIMESTAMP,
    duration_ms         BIGINT,
    failure_reason      VARCHAR(2000),
    CONSTRAINT uq_reconciliation_runs_run_id UNIQUE (run_id)
);

CREATE INDEX idx_reconciliation_runs_trade_date ON reconciliation_runs (trade_date);
CREATE INDEX idx_reconciliation_runs_status     ON reconciliation_runs (status);

-- ---------------------------------------------------------------------------
-- Breaks: every discrepancy a run detected. A null position means that side
-- was absent (MISSING_SETTLEMENT / MISSING_INTERNAL). version is for
-- optimistic locking of operator actions.
-- ---------------------------------------------------------------------------
CREATE TABLE breaks (
    id                  BIGSERIAL      PRIMARY KEY,
    version             BIGINT         NOT NULL DEFAULT 0,
    break_id            VARCHAR(100)   NOT NULL,
    run_id              VARCHAR(100)   NOT NULL,
    trade_date          DATE           NOT NULL,
    symbol              VARCHAR(20)    NOT NULL,
    internal_position   NUMERIC(18, 8),
    settlement_position NUMERIC(18, 2),
    difference          NUMERIC(18, 8) NOT NULL,
    category            VARCHAR(30)    NOT NULL,
    status              VARCHAR(20)    NOT NULL,
    detected_at         TIMESTAMP      NOT NULL,
    resolved_at         TIMESTAMP,
    resolution_note     VARCHAR(2000),
    CONSTRAINT uq_breaks_break_id UNIQUE (break_id),
    CONSTRAINT fk_breaks_run FOREIGN KEY (run_id) REFERENCES reconciliation_runs (run_id),
    CONSTRAINT ck_breaks_has_a_side CHECK (internal_position IS NOT NULL OR settlement_position IS NOT NULL)
);

CREATE INDEX idx_breaks_run_id            ON breaks (run_id);
CREATE INDEX idx_breaks_trade_date_status ON breaks (trade_date, status);
CREATE INDEX idx_breaks_symbol            ON breaks (symbol);

-- ---------------------------------------------------------------------------
-- Audit log: append-only record of every state change, with who made it.
-- ---------------------------------------------------------------------------
CREATE TABLE audit_log (
    id          BIGSERIAL     PRIMARY KEY,
    entity_type VARCHAR(50)   NOT NULL,
    entity_id   VARCHAR(100)  NOT NULL,
    action      VARCHAR(50)   NOT NULL,
    actor       VARCHAR(100)  NOT NULL,
    detail      VARCHAR(4000),
    created_at  TIMESTAMP     NOT NULL
);

CREATE INDEX idx_audit_log_entity ON audit_log (entity_type, entity_id);
