-- =============================================================================
-- V1: full schema for the e-voting prototype (PostgreSQL 14+).
--
-- Visibility legend used in the comments below:
--   PUBLIC  - may be shown to anyone (board, register, ...)
--   PRIVATE - never leaves the server (identity-linked or secret)
--
-- Districts and contests are included from the start, so local elections work:
-- each contest has its own bulletin board, hash chain, mix and register.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- Shared types
-- -----------------------------------------------------------------------------

-- Every hash in the system is SHA-256 written as 64 lowercase hex characters.
CREATE DOMAIN sha256_hex AS CHAR(64)
    CHECK (VALUE ~ '^[0-9a-f]{64}$');

-- Lifecycle of the election day as a whole.
CREATE TYPE election_status AS ENUM ('SETUP', 'OPEN', 'CLOSED', 'MIXING', 'TALLIED');

-- ACCEPTED ballots go into the mix; EXCLUDED_IN_PERSON ones were overridden
-- by an in-person vote and are left out of the mix input.
CREATE TYPE ballot_status AS ENUM ('ACCEPTED', 'EXCLUDED_IN_PERSON');

-- What a challenge (nonce) is for: logging in, or signing one specific ballot.
CREATE TYPE nonce_purpose AS ENUM ('LOGIN', 'CAST');

-- Result of checking one decrypted register line.
CREATE TYPE register_status AS ENUM ('VALID', 'INVALID_CANDIDATE', 'DUPLICATE_TRACKER');

-- -----------------------------------------------------------------------------
-- Election setup (PUBLIC)
-- -----------------------------------------------------------------------------

-- One row per election day (e.g. "Local elections 2027").
CREATE TABLE elections (
    id              UUID PRIMARY KEY,
    name            TEXT            NOT NULL,
    status          election_status NOT NULL DEFAULT 'SETUP',
    opens_at        TIMESTAMPTZ     NOT NULL,
    closes_at       TIMESTAMPTZ     NOT NULL,
    group_params    JSONB           NOT NULL,   -- ElGamal group {p, q, g}
    public_key      TEXT            NOT NULL,   -- election public key (hex)
    key_fingerprint sha256_hex      NOT NULL,   -- SHA-256 of public_key, published widely
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT window_is_positive CHECK (closes_at > opens_at)
);

-- A geographic unit that has its own races: a municipality, a region, ...
CREATE TABLE districts (
    id   TEXT PRIMARY KEY,                       -- e.g. 'SOF', 'PDV'
    name TEXT NOT NULL UNIQUE,
    kind TEXT NOT NULL                           -- 'MUNICIPALITY', 'REGION', ...
);

-- One race in one district (mayor of Sofia, council of Plovdiv, ...).
-- Freezing and the mix happen per contest.
CREATE TABLE contests (
    id             UUID PRIMARY KEY,
    election_id    UUID       NOT NULL REFERENCES elections,
    district_id    TEXT       NOT NULL REFERENCES districts,
    name           TEXT       NOT NULL,
    kind           TEXT       NOT NULL,          -- 'MAYOR', 'COUNCIL', ...
    genesis_hash   sha256_hex NOT NULL,          -- prev_hash of board entry #1
    frozen_at      TIMESTAMPTZ,                  -- when the mix input was fixed
    mix_input_hash sha256_hex,                   -- hash of that fixed input
    UNIQUE (election_id, district_id, name),
    CONSTRAINT freeze_is_atomic CHECK ((frozen_at IS NULL) = (mix_input_hash IS NULL))
);

-- The choices in a contest. "code" is the small number that is encrypted.
CREATE TABLE candidates (
    contest_id UUID     NOT NULL REFERENCES contests,
    code       SMALLINT NOT NULL CHECK (code > 0),
    label      TEXT     NOT NULL,
    PRIMARY KEY (contest_id, code),
    UNIQUE (contest_id, label)
);

-- -----------------------------------------------------------------------------
-- Mock population register (PRIVATE). In production this table does not
-- exist: EligibilityRegistry queries the real register instead.
-- -----------------------------------------------------------------------------
CREATE TABLE citizens (
    citizen_id  BIGSERIAL PRIMARY KEY,
    national_id TEXT        NOT NULL UNIQUE CHECK (national_id ~ '^[0-9]{10}$'),
    birth_date  DATE        NOT NULL,
    eligible    BOOLEAN     NOT NULL,            -- other disqualifications
    district_id TEXT        NOT NULL REFERENCES districts,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- -----------------------------------------------------------------------------
-- Login state (PRIVATE)
-- -----------------------------------------------------------------------------

-- A logged-in voter. Holds the HMAC voter key, never the national ID.
CREATE TABLE sessions (
    id          UUID PRIMARY KEY,
    election_id UUID        NOT NULL REFERENCES elections,
    voter_key   sha256_hex  NOT NULL,            -- HMAC-SHA256(pepper, national_id)
    district_id TEXT        NOT NULL REFERENCES districts,  -- from the register
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX sessions_expiry ON sessions (expires_at);

-- Single-use challenges the voter signs with their eID.
CREATE TABLE nonces (
    nonce           CHAR(43)      PRIMARY KEY CHECK (nonce ~ '^[A-Za-z0-9_-]{43}$'),  -- 32 random bytes, base64url
    purpose         nonce_purpose NOT NULL,
    session_id      UUID REFERENCES sessions ON DELETE CASCADE,
    contest_id      UUID REFERENCES contests,
    ciphertext_hash sha256_hex,
    expires_at      TIMESTAMPTZ   NOT NULL,
    used_at         TIMESTAMPTZ,
    -- LOGIN nonces belong to nobody yet; CAST nonces are bound to one session,
    -- one contest and one exact ciphertext.
    CONSTRAINT purpose_shape CHECK (
        (purpose = 'LOGIN' AND session_id IS NULL AND contest_id IS NULL AND ciphertext_hash IS NULL)
     OR (purpose = 'CAST'  AND session_id IS NOT NULL AND contest_id IS NOT NULL AND ciphertext_hash IS NOT NULL))
);

-- -----------------------------------------------------------------------------
-- Bulletin board (PUBLIC, append-only, one hash chain per contest)
-- -----------------------------------------------------------------------------

-- The current end of each contest's chain. The cast transaction locks this
-- row (SELECT ... FOR UPDATE) so two ballots can never get the same seq.
CREATE TABLE board_heads (
    contest_id UUID PRIMARY KEY REFERENCES contests,
    seq        BIGINT     NOT NULL CHECK (seq >= 0),
    hash       sha256_hex NOT NULL
);

-- One row per accepted ballot. No timestamp on purpose (timing correlation).
CREATE TABLE bulletin_board (
    contest_id   UUID       NOT NULL REFERENCES contests,
    seq          BIGINT     NOT NULL CHECK (seq >= 1),
    ciphertext   BYTEA      NOT NULL,            -- encrypted (tracker, candidate)
    receipt_hash sha256_hex NOT NULL,            -- SHA-256(ciphertext), the voter's receipt
    prev_hash    sha256_hex NOT NULL,            -- entry_hash of seq-1 (genesis for seq 1)
    entry_hash   sha256_hex NOT NULL,            -- SHA-256(prev_hash || seq || receipt_hash)
    PRIMARY KEY (contest_id, seq),
    UNIQUE (contest_id, receipt_hash)
);

-- -----------------------------------------------------------------------------
-- Signed ballots (PRIVATE): the double envelope. Links a voter to their board
-- entry until the mix; never published.
-- -----------------------------------------------------------------------------
CREATE TABLE signed_ballots (
    id               BIGSERIAL PRIMARY KEY,
    contest_id       UUID          NOT NULL,
    voter_key        sha256_hex    NOT NULL,
    board_seq        BIGINT        NOT NULL,
    signature        BYTEA         NOT NULL,     -- eID signature container incl. certificate
    signer_cert_hash sha256_hex    NOT NULL,
    status           ballot_status NOT NULL DEFAULT 'ACCEPTED',
    received_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT one_vote_per_voter      UNIQUE (contest_id, voter_key),
    CONSTRAINT one_signature_per_entry UNIQUE (contest_id, board_seq),
    FOREIGN KEY (contest_id, board_seq) REFERENCES bulletin_board (contest_id, seq)
);

-- Each import of the authority's in-person voter list. Counts only, no IDs.
CREATE TABLE exclusion_imports (
    id              BIGSERIAL PRIMARY KEY,
    contest_id      UUID        NOT NULL REFERENCES contests,
    submitted_count INT         NOT NULL CHECK (submitted_count >= 0),
    matched_count   INT         NOT NULL CHECK (matched_count >= 0),
    imported_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (matched_count <= submitted_count)
);

-- -----------------------------------------------------------------------------
-- Cast-or-audit reveals (PUBLIC, append-only). No voter reference.
-- -----------------------------------------------------------------------------
CREATE TABLE audited_ballots (
    id             BIGSERIAL PRIMARY KEY,
    contest_id     UUID     NOT NULL REFERENCES contests,
    ciphertext     BYTEA    NOT NULL,
    tracker        TEXT     NOT NULL,
    candidate_code SMALLINT NOT NULL,
    randomness     TEXT     NOT NULL             -- revealed so anyone can re-encrypt
);

-- -----------------------------------------------------------------------------
-- Mixing and result (PUBLIC)
-- -----------------------------------------------------------------------------

-- One row per trustee shuffle. The application checks that stage 1's input
-- equals contests.mix_input_hash and each later input equals the previous output.
CREATE TABLE mix_stages (
    contest_id  UUID       NOT NULL REFERENCES contests,
    stage_no    INT        NOT NULL CHECK (stage_no >= 1),
    trustee     TEXT       NOT NULL,
    input_hash  sha256_hex NOT NULL,
    output_hash sha256_hex NOT NULL,
    proof       BYTEA,                           -- shuffle proof (segment 8)
    PRIMARY KEY (contest_id, stage_no)
);

-- The re-encrypted ciphertexts each stage produced, in output order.
CREATE TABLE mix_items (
    contest_id UUID   NOT NULL,
    stage_no   INT    NOT NULL,
    idx        INT    NOT NULL CHECK (idx >= 0),
    ciphertext BYTEA  NOT NULL,
    PRIMARY KEY (contest_id, stage_no, idx),
    FOREIGN KEY (contest_id, stage_no) REFERENCES mix_stages
);

-- The decrypted, shuffled list voters search by tracker.
CREATE TABLE register (
    contest_id     UUID            NOT NULL REFERENCES contests,
    pos            INT             NOT NULL CHECK (pos >= 0),  -- position after the shuffle
    tracker        TEXT            NOT NULL,     -- text, so garbage can still be shown
    candidate_code INT             NOT NULL,
    status         register_status NOT NULL,
    PRIMARY KEY (contest_id, pos)
);
CREATE INDEX register_by_tracker ON register (contest_id, tracker);

-- Totals per candidate; candidates with zero votes still appear.
CREATE VIEW tally AS
SELECT c.contest_id,
       c.code  AS candidate_code,
       c.label,
       COUNT(r.pos) AS votes
FROM candidates c
LEFT JOIN register r
       ON r.contest_id = c.contest_id
      AND r.candidate_code = c.code
      AND r.status = 'VALID'
GROUP BY c.contest_id, c.code, c.label;

-- -----------------------------------------------------------------------------
-- Operations log (PRIVATE). Never store IPs or voter keys here.
-- -----------------------------------------------------------------------------
CREATE TABLE audit_log (
    id      BIGSERIAL PRIMARY KEY,
    at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    event   TEXT        NOT NULL,
    details JSONB       NOT NULL DEFAULT '{}'
);

-- -----------------------------------------------------------------------------
-- Append-only protection. A safety net against bugs and casual tampering;
-- a superuser can still disable triggers, which is why the hash chain exists.
-- -----------------------------------------------------------------------------
CREATE FUNCTION forbid_change() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'table % is append-only (% not allowed)', TG_TABLE_NAME, TG_OP;
END;
$$;

CREATE TRIGGER bulletin_board_no_update BEFORE UPDATE OR DELETE ON bulletin_board
    FOR EACH ROW EXECUTE FUNCTION forbid_change();
CREATE TRIGGER bulletin_board_no_truncate BEFORE TRUNCATE ON bulletin_board
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_change();

CREATE TRIGGER audited_ballots_no_update BEFORE UPDATE OR DELETE ON audited_ballots
    FOR EACH ROW EXECUTE FUNCTION forbid_change();
CREATE TRIGGER audited_ballots_no_truncate BEFORE TRUNCATE ON audited_ballots
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_change();
