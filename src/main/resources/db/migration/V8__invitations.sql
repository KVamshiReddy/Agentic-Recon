-- ---------------------------------------------------------------------------
-- Invitations: a new person gets a link by email to choose their own password.
-- Only a SHA-256 hash of the link's secret is stored. Everyone who was here
-- before already has a password, so they have joined.
-- ---------------------------------------------------------------------------

ALTER TABLE users ADD COLUMN email VARCHAR(254);
ALTER TABLE users ADD COLUMN joined BOOLEAN DEFAULT TRUE NOT NULL;
ALTER TABLE users ADD COLUMN invite_hash VARCHAR(64);
ALTER TABLE users ADD COLUMN invite_expires_at TIMESTAMP;

ALTER TABLE users ADD CONSTRAINT uq_users_invite_hash UNIQUE (invite_hash);
