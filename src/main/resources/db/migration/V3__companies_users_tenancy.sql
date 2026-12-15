-- ---------------------------------------------------------------------------
-- Sign-in and multi-tenancy.
--
-- A company is one customer of the platform. People sign in as users of a
-- company; agents and other programs use the company's API keys. Every row of
-- business data belongs to exactly one company, and every query filters by it.
-- ---------------------------------------------------------------------------
CREATE TABLE companies (
    id          BIGSERIAL    PRIMARY KEY,
    code        VARCHAR(50)  NOT NULL,
    name        VARCHAR(200) NOT NULL,
    created_at  TIMESTAMP    NOT NULL,
    CONSTRAINT uq_companies_code UNIQUE (code)
);

-- Everything recorded before this migration belongs to this company.
INSERT INTO companies (code, name, created_at) VALUES ('DEFAULT', 'Default company', CURRENT_TIMESTAMP);

-- role: ADMIN or OPERATOR. platform_admin: may create companies.
CREATE TABLE users (
    id              BIGSERIAL     PRIMARY KEY,
    company_id      BIGINT        NOT NULL,
    username        VARCHAR(100)  NOT NULL,
    display_name    VARCHAR(200)  NOT NULL,
    password_hash   VARCHAR(200)  NOT NULL,
    role            VARCHAR(20)   NOT NULL,
    platform_admin  BOOLEAN       NOT NULL DEFAULT FALSE,
    enabled         BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMP     NOT NULL,
    CONSTRAINT uq_users_username UNIQUE (username),
    CONSTRAINT fk_users_company FOREIGN KEY (company_id) REFERENCES companies (id)
);

-- Keys for agents and other programs. Only a SHA-256 hash of the key is kept;
-- the key itself is shown once, when it is created. key_prefix is the start of
-- the key, so people can tell their keys apart.
CREATE TABLE api_keys (
    id            BIGSERIAL     PRIMARY KEY,
    company_id    BIGINT        NOT NULL,
    name          VARCHAR(100)  NOT NULL,
    key_prefix    VARCHAR(20)   NOT NULL,
    key_hash      VARCHAR(64)   NOT NULL,
    role          VARCHAR(20)   NOT NULL,
    created_at    TIMESTAMP     NOT NULL,
    created_by    VARCHAR(100)  NOT NULL,
    last_used_at  TIMESTAMP,
    revoked_at    TIMESTAMP,
    CONSTRAINT uq_api_keys_hash UNIQUE (key_hash),
    CONSTRAINT uq_api_keys_name UNIQUE (company_id, name),
    CONSTRAINT fk_api_keys_company FOREIGN KEY (company_id) REFERENCES companies (id)
);

-- ---------------------------------------------------------------------------
-- A company on every table of business data, filled in for existing rows.
-- ---------------------------------------------------------------------------
ALTER TABLE trade_records           ADD COLUMN company_id BIGINT;
ALTER TABLE settlement_records      ADD COLUMN company_id BIGINT;
ALTER TABLE reconciliation_runs     ADD COLUMN company_id BIGINT;
ALTER TABLE breaks                  ADD COLUMN company_id BIGINT;
ALTER TABLE audit_log               ADD COLUMN company_id BIGINT;
ALTER TABLE reconciliation_profiles ADD COLUMN company_id BIGINT;

UPDATE trade_records           SET company_id = (SELECT id FROM companies WHERE code = 'DEFAULT');
UPDATE settlement_records      SET company_id = (SELECT id FROM companies WHERE code = 'DEFAULT');
UPDATE reconciliation_runs     SET company_id = (SELECT id FROM companies WHERE code = 'DEFAULT');
UPDATE breaks                  SET company_id = (SELECT id FROM companies WHERE code = 'DEFAULT');
UPDATE audit_log               SET company_id = (SELECT id FROM companies WHERE code = 'DEFAULT');
UPDATE reconciliation_profiles SET company_id = (SELECT id FROM companies WHERE code = 'DEFAULT');

ALTER TABLE trade_records           ALTER COLUMN company_id SET NOT NULL;
ALTER TABLE settlement_records      ALTER COLUMN company_id SET NOT NULL;
ALTER TABLE reconciliation_runs     ALTER COLUMN company_id SET NOT NULL;
ALTER TABLE breaks                  ALTER COLUMN company_id SET NOT NULL;
ALTER TABLE audit_log               ALTER COLUMN company_id SET NOT NULL;
ALTER TABLE reconciliation_profiles ALTER COLUMN company_id SET NOT NULL;

ALTER TABLE trade_records           ADD CONSTRAINT fk_trade_records_company       FOREIGN KEY (company_id) REFERENCES companies (id);
ALTER TABLE settlement_records      ADD CONSTRAINT fk_settlement_records_company  FOREIGN KEY (company_id) REFERENCES companies (id);
ALTER TABLE reconciliation_runs     ADD CONSTRAINT fk_reconciliation_runs_company FOREIGN KEY (company_id) REFERENCES companies (id);
ALTER TABLE breaks                  ADD CONSTRAINT fk_breaks_company              FOREIGN KEY (company_id) REFERENCES companies (id);
ALTER TABLE audit_log               ADD CONSTRAINT fk_audit_log_company           FOREIGN KEY (company_id) REFERENCES companies (id);
ALTER TABLE reconciliation_profiles ADD CONSTRAINT fk_profiles_company            FOREIGN KEY (company_id) REFERENCES companies (id);

-- Uniqueness is per company: two companies may use the same fill id, or both
-- load settlement for the same day.
ALTER TABLE trade_records      DROP CONSTRAINT uq_trade_records_fill;
ALTER TABLE trade_records      ADD CONSTRAINT uq_trade_records_fill UNIQUE (company_id, fill_id, trade_date);
ALTER TABLE settlement_records DROP CONSTRAINT uq_settlement_records_symbol;
ALTER TABLE settlement_records ADD CONSTRAINT uq_settlement_records_symbol UNIQUE (company_id, trade_date, symbol);

-- One profile per company. Its code is the company's code.
ALTER TABLE reconciliation_profiles DROP CONSTRAINT uq_reconciliation_profiles_code;
ALTER TABLE reconciliation_profiles ADD CONSTRAINT uq_reconciliation_profiles_company UNIQUE (company_id);

-- Every query starts with the company, so every index does too.
DROP INDEX idx_trade_records_date_symbol;
CREATE INDEX idx_trade_records_date_symbol ON trade_records (company_id, trade_date, symbol);
DROP INDEX idx_reconciliation_runs_trade_date;
CREATE INDEX idx_reconciliation_runs_trade_date ON reconciliation_runs (company_id, trade_date);
DROP INDEX idx_breaks_trade_date_status;
CREATE INDEX idx_breaks_trade_date_status ON breaks (company_id, trade_date, status);
DROP INDEX idx_audit_log_entity;
CREATE INDEX idx_audit_log_entity ON audit_log (company_id, entity_type, entity_id);
