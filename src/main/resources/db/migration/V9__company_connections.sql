-- ---------------------------------------------------------------------------
-- What each company connects to: its own Slack channel, and whether the AI may
-- read its breaks. A company without a row has the defaults: no Slack, AI
-- allowed. The Slack address is a secret, stored encrypted (SecretBox).
-- ---------------------------------------------------------------------------

CREATE TABLE company_connections (
    company_id     BIGINT        PRIMARY KEY,
    ai_allowed     BOOLEAN       DEFAULT TRUE NOT NULL,
    slack_webhook  VARCHAR(1000),
    slack_set_at   TIMESTAMP,
    slack_set_by   VARCHAR(200),
    slack_problem  VARCHAR(500),
    CONSTRAINT fk_company_connections_company FOREIGN KEY (company_id) REFERENCES companies (id)
);

-- When someone last asked for a link with "Forgot password?", to limit how often one is sent.
ALTER TABLE users ADD COLUMN reset_asked_at TIMESTAMP;
