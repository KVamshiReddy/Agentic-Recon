-- ---------------------------------------------------------------------------
-- Buy or sell, and cancelled fills.
--
-- shares stays a positive quantity; the side says which way it moved the
-- position. A day's ledger position is buys minus sells, so it can be
-- negative (more sold than bought that day), and so can a settled position.
--
-- A fill is never deleted. Cancelling it stamps who, when and why, and the
-- position sums leave it out from then on.
-- ---------------------------------------------------------------------------

-- Every fill recorded before this change was a buy.
ALTER TABLE trade_records ADD COLUMN side VARCHAR(4) NOT NULL DEFAULT 'BUY';
ALTER TABLE trade_records ADD CONSTRAINT ck_trade_records_side CHECK (side IN ('BUY', 'SELL'));

ALTER TABLE trade_records ADD COLUMN cancelled_at  TIMESTAMP;
ALTER TABLE trade_records ADD COLUMN cancelled_by  VARCHAR(100);
ALTER TABLE trade_records ADD COLUMN cancel_reason VARCHAR(1000);

-- A net sold position settles as a negative quantity.
ALTER TABLE settlement_records DROP CONSTRAINT ck_settlement_records_shares;
