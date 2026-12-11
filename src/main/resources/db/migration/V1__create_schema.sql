-- ---------------------------------------------------------------------------
-- Internal ledger: every fractional fill at full 8-decimal precision.
-- Range-partitioned by trade_date so a single-day reconciliation query
-- touches exactly one partition.
-- ---------------------------------------------------------------------------
CREATE TABLE trade_records (
    id                BIGSERIAL,
    fill_id           VARCHAR(100)   NOT NULL,
    user_id           VARCHAR(100)   NOT NULL,
    symbol            VARCHAR(20)    NOT NULL,
    shares            NUMERIC(18, 8) NOT NULL,
    price             NUMERIC(18, 8) NOT NULL,
    notional          NUMERIC(18, 8) NOT NULL,
    trade_date        DATE           NOT NULL,
    created_at        TIMESTAMP      NOT NULL DEFAULT NOW(),
    PRIMARY KEY (id, trade_date),
    UNIQUE (fill_id, trade_date)
) PARTITION BY RANGE (trade_date);

-- Monthly partitions for 2026-01 .. 2027-12.
-- Generated in a loop rather than hand-listed: a missing partition makes
-- every insert for that month fail outright, so the range is kept wide.
DO $$
DECLARE
    month_start DATE := DATE '2026-01-01';
    month_end   DATE;
BEGIN
    WHILE month_start < DATE '2028-01-01' LOOP
        month_end := month_start + INTERVAL '1 month';
        EXECUTE format(
            'CREATE TABLE IF NOT EXISTS trade_records_%s PARTITION OF trade_records '
            || 'FOR VALUES FROM (%L) TO (%L)',
            to_char(month_start, 'YYYY_MM'),
            month_start,
            month_end
        );
        month_start := month_end;
    END LOOP;
END $$;

CREATE INDEX idx_trade_records_symbol_date ON trade_records (symbol, trade_date);
CREATE INDEX idx_trade_records_fill_id     ON trade_records (fill_id);

-- ---------------------------------------------------------------------------
-- Settlement records: the clearing house view, rounded to 2dp.
-- The precision gap against trade_records is the source of every break.
-- ---------------------------------------------------------------------------
CREATE TABLE settlement_records (
    id                BIGSERIAL      PRIMARY KEY,
    symbol            VARCHAR(20)    NOT NULL,
    settled_shares    NUMERIC(18, 2) NOT NULL,
    settlement_date   DATE           NOT NULL,
    created_at        TIMESTAMP      NOT NULL DEFAULT NOW(),
    UNIQUE (symbol, settlement_date)
);

-- ---------------------------------------------------------------------------
-- Reconciliation runs: one row per engine execution.
-- ---------------------------------------------------------------------------
CREATE TABLE reconciliation_runs (
    id                  BIGSERIAL    PRIMARY KEY,
    run_id              VARCHAR(100) NOT NULL UNIQUE,
    run_date            DATE         NOT NULL,
    status              VARCHAR(30)  NOT NULL,
    total_symbols       INT          DEFAULT 0,
    symbols_processed   INT          DEFAULT 0,
    breaks_detected     INT          DEFAULT 0,
    auto_resolved       INT          DEFAULT 0,
    escalated           INT          DEFAULT 0,
    started_at          TIMESTAMP    NOT NULL,
    completed_at        TIMESTAMP,
    duration_ms         BIGINT
);

CREATE INDEX idx_reconciliation_runs_run_date ON reconciliation_runs (run_date);

-- ---------------------------------------------------------------------------
-- Breaks: every discrepancy detected between ledger and settlement.
-- ---------------------------------------------------------------------------
CREATE TABLE breaks (
    id                  BIGSERIAL      PRIMARY KEY,
    break_id            VARCHAR(100)   NOT NULL UNIQUE,
    run_id              VARCHAR(100)   NOT NULL,
    symbol              VARCHAR(20)    NOT NULL,
    internal_position   NUMERIC(18, 8) NOT NULL,
    settlement_position NUMERIC(18, 2) NOT NULL,
    difference          NUMERIC(18, 8) NOT NULL,
    category            VARCHAR(50)    NOT NULL,
    status              VARCHAR(30)    NOT NULL,
    detected_at         TIMESTAMP      NOT NULL,
    resolved_at         TIMESTAMP,
    resolution_note     TEXT
);

CREATE INDEX idx_breaks_run_id ON breaks (run_id);
CREATE INDEX idx_breaks_status ON breaks (status);
CREATE INDEX idx_breaks_symbol ON breaks (symbol);

-- ---------------------------------------------------------------------------
-- Audit log: append-only record of every state transition.
-- ---------------------------------------------------------------------------
CREATE TABLE audit_log (
    id          BIGSERIAL    PRIMARY KEY,
    entity_type VARCHAR(50)  NOT NULL,
    entity_id   VARCHAR(100) NOT NULL,
    action      VARCHAR(100) NOT NULL,
    detail      TEXT,
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_audit_log_entity ON audit_log (entity_type, entity_id);
