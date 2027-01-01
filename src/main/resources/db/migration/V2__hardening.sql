-- =============================================================================
-- V2: Trustee ceremony/decryption proofs (segments 7-8) and database roles.
-- =============================================================================

-- Threshold configuration and Feldman VSS commitments per election (PUBLIC).
CREATE TABLE trustee_ceremony (
    election_id    UUID  PRIMARY KEY REFERENCES elections,
    threshold      INT   NOT NULL CHECK (threshold >= 1),
    total_trustees INT   NOT NULL CHECK (total_trustees >= threshold),
    commitments    JSONB NOT NULL
);

-- Each trustee's public share Y_i = g^{s_i} mod p (PUBLIC).
CREATE TABLE trustee_keys (
    election_id  UUID NOT NULL REFERENCES elections,
    trustee_idx  INT  NOT NULL CHECK (trustee_idx >= 1),
    trustee      TEXT NOT NULL,
    public_share TEXT NOT NULL,
    PRIMARY KEY (election_id, trustee_idx),
    UNIQUE (election_id, trustee)
);

-- Each participating trustee's partial decryption + Chaum-Pedersen DLEQ proofs (PUBLIC).
CREATE TABLE decryption_shares (
    contest_id  UUID        NOT NULL REFERENCES contests,
    trustee_idx INT         NOT NULL CHECK (trustee_idx >= 1),
    trustee     TEXT        NOT NULL,
    proof       BYTEA       NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (contest_id, trustee_idx)
);

-- Read-only database role for public views / standalone verification replicas.
-- Grants SELECT only on public tables; explicitly revokes all private tables.
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'public_reader') THEN
        CREATE ROLE public_reader NOLOGIN;
    END IF;
END
$$;

GRANT USAGE ON SCHEMA public TO public_reader;
GRANT SELECT ON elections, districts, contests, candidates,
                 bulletin_board, board_heads, audited_ballots,
                 exclusion_imports, mix_stages, mix_items,
                 register, tally, trustee_ceremony, trustee_keys, decryption_shares
    TO public_reader;
REVOKE ALL ON citizens, sessions, nonces, signed_ballots, audit_log FROM PUBLIC, public_reader;
