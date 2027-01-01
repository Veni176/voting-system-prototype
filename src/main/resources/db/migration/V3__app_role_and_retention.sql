-- =============================================================================
-- V3: least-privilege role for the application, and keeping the cast nonce
-- with each signed ballot so signature audits survive session cleanup.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Signature audits must not depend on short-lived rows.
--
-- The eID signature on a ballot covers ballot:v1|election|contest|NONCE|hash.
-- Nonces belong to sessions (ON DELETE CASCADE), and expired sessions are
-- purged every few minutes, so the nonce must be stored with the ballot itself.
-- Nullable only because rows cast before V3 don't have it; the application
-- always fills it.
-- -----------------------------------------------------------------------------
ALTER TABLE signed_ballots
    ADD COLUMN cast_nonce CHAR(43) CHECK (cast_nonce ~ '^[A-Za-z0-9_-]{43}$');

-- -----------------------------------------------------------------------------
-- 2. voting_app: the role the web application runs as.
--
-- Migrations run as the schema owner; the application connects as a login
-- user that is a member of voting_app (or does SET ROLE voting_app). It gets
-- exactly the privileges the code uses, and nothing else. In particular:
--   * no UPDATE / DELETE / TRUNCATE on bulletin_board or audited_ballots, so
--     the board is append-only by privilege, not only by trigger;
--   * no UPDATE / DELETE on audit_log;
--   * not the owner of any table, so it cannot ALTER TABLE ... DISABLE TRIGGER;
--   * no access to flyway_schema_history.
-- New tables in later migrations get NO access until granted explicitly
-- (a test fails if a table is left without grants).
-- -----------------------------------------------------------------------------
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'voting_app') THEN
        CREATE ROLE voting_app NOLOGIN;
    END IF;
END
$$;

GRANT USAGE ON SCHEMA public TO voting_app;

-- Setup (SELECT ... FOR UPDATE / FOR SHARE also needs UPDATE)
GRANT SELECT, INSERT, UPDATE         ON elections, districts             TO voting_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON contests, candidates             TO voting_app;

-- Mock population register (production: replaced by the real register, no grant)
GRANT SELECT, INSERT, UPDATE         ON citizens                         TO voting_app;

-- Login state
GRANT SELECT, INSERT, DELETE         ON sessions                         TO voting_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON nonces                           TO voting_app;

-- Casting
GRANT SELECT, INSERT, UPDATE, DELETE ON board_heads                      TO voting_app;  -- DELETE: contest removal in SETUP
GRANT SELECT, INSERT                 ON bulletin_board, audited_ballots  TO voting_app;  -- append-only
GRANT SELECT, INSERT, UPDATE, DELETE ON signed_ballots                   TO voting_app;  -- UPDATE: exclusions, DELETE: retention purge
GRANT SELECT, INSERT                 ON exclusion_imports                TO voting_app;

-- Mix and result
GRANT SELECT, INSERT                 ON mix_stages, mix_items, register  TO voting_app;
GRANT SELECT                         ON tally                            TO voting_app;
GRANT SELECT, INSERT                 ON trustee_ceremony, trustee_keys   TO voting_app;
GRANT SELECT, INSERT, UPDATE         ON decryption_shares                TO voting_app;  -- upsert of a resubmitted share

-- Operations log: append and read only
GRANT SELECT, INSERT                 ON audit_log                        TO voting_app;

-- BIGSERIAL columns
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO voting_app;
