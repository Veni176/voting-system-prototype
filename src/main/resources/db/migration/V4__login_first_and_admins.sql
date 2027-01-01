-- =============================================================================
-- V4: log in once, see every running election for your district; and
-- administrators who log in with their own eID through a separate portal.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. A voter session no longer belongs to one election.
--
-- The voter logs in once. The ballot then shows the contests of every election
-- that is running right now in the voter's district (from the register).
-- Which election a ballot belongs to follows from its contest.
-- -----------------------------------------------------------------------------
ALTER TABLE sessions DROP COLUMN election_id;

-- -----------------------------------------------------------------------------
-- 2. Administrators.
--
-- Admins are ordinary citizens with an eID. Being on this list lets them log
-- in to the admin portal; it changes nothing about how they vote. The list is
-- keyed by personal number because that is what their eID certificate proves.
-- The first admins come from a setting (VOTING_BOOTSTRAP_ADMINS) at startup;
-- after that, admins add and remove each other from the admin pages.
-- -----------------------------------------------------------------------------
CREATE TABLE administrators (
    id          BIGSERIAL   PRIMARY KEY,
    national_id TEXT        NOT NULL UNIQUE CHECK (national_id ~ '^[0-9]{10}$'),
    name        TEXT        NOT NULL CHECK (length(name) BETWEEN 1 AND 200),
    added_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    added_by    BIGINT      REFERENCES administrators ON DELETE SET NULL  -- NULL: from the setting
);

-- Admin sessions are separate from voter sessions: a different table and a
-- different cookie. An admin session can't vote, and a voter session can't
-- reach the admin API. Removing an admin ends their sessions at once.
CREATE TABLE admin_sessions (
    id          UUID        PRIMARY KEY,
    admin_id    BIGINT      NOT NULL REFERENCES administrators ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX admin_sessions_expiry ON admin_sessions (expires_at);

GRANT SELECT, INSERT, UPDATE, DELETE ON administrators, admin_sessions TO voting_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO voting_app;
