-- Stable login sessions are independent of rotating refresh tokens.
CREATE TABLE auth_sessions (
 id UUID PRIMARY KEY,
 member_id BIGINT NOT NULL REFERENCES members(id),
 expires_at TIMESTAMPTZ NOT NULL,
 revoked BOOLEAN NOT NULL DEFAULT FALSE,
 revoked_at TIMESTAMPTZ,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_auth_sessions_member ON auth_sessions(member_id);
ALTER TABLE refresh_sessions
 ADD COLUMN auth_session_id UUID REFERENCES auth_sessions(id);
-- Existing tokens without a session ID must be refreshed by logging in again.
CREATE INDEX idx_refresh_auth_session ON refresh_sessions(auth_session_id);
