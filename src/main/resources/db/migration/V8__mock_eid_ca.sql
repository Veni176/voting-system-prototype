-- The mock eID's certificate authority (only used with voting.mock-eid.enabled).
-- Kept across restarts so that signatures on ballots cast before a restart can
-- still be checked against the same root. The private key is sealed with a key
-- derived from the pepper (config/PepperSeal); a real eID provider's root is
-- outside this system entirely.
CREATE TABLE mock_eid_ca (
    id          INT         PRIMARY KEY CHECK (id = 1),   -- one row
    certificate BYTEA       NOT NULL,                     -- DER
    sealed_key  BYTEA       NOT NULL,                     -- PKCS#8, sealed
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

GRANT SELECT, INSERT ON mock_eid_ca TO voting_app;
