-- ---------------------------------------------------------------------------
-- Column mappings people confirmed for settlement files.
--
-- A clearing house sends the same layout every day, so once someone has said
-- which column holds the symbol and which the settled shares, the next file
-- with the same header is read the same way without asking again.
--
-- header_signature is a SHA-256 of the header's column names (lower case,
-- letters and digits only, in order). Column names are stored as they appear
-- in the file. suggested_by says where the confirmed suggestion came from:
-- AI, MANUAL (chosen by hand) or SAVED (an earlier mapping, confirmed again).
-- ---------------------------------------------------------------------------
CREATE TABLE settlement_column_mappings (
    id                 BIGSERIAL      PRIMARY KEY,
    company_id         BIGINT         NOT NULL,
    header_signature   VARCHAR(64)    NOT NULL,
    header_text        VARCHAR(4000)  NOT NULL,
    symbol_column      VARCHAR(200)   NOT NULL,
    quantity_column    VARCHAR(200)   NOT NULL,
    trade_date_column  VARCHAR(200),
    suggested_by       VARCHAR(20)    NOT NULL,
    confirmed_by       VARCHAR(100)   NOT NULL,
    confirmed_at       TIMESTAMP      NOT NULL,
    CONSTRAINT uq_settlement_column_mappings UNIQUE (company_id, header_signature),
    CONSTRAINT fk_settlement_column_mappings_company FOREIGN KEY (company_id) REFERENCES companies (id)
);
