-- 1. People who voted in person, entered by an administrator while the election
--    runs. An in-person vote outweighs an online one: when the election closes,
--    each listed person's online ballots in that election are excluded from the
--    count before the mix (ElectionLifecycleService.freezeContest).
--
--    The national ID itself is never stored: voter_key is the same keyed hash
--    (HMAC with the pepper) that signed_ballots uses, so the two can be matched.
--    national_id_masked ("******1234") is only for the admin list. Nothing here
--    says whether the person also voted online; that is only counted at close.
CREATE TABLE in_person_voters (
    id                 BIGSERIAL   PRIMARY KEY,
    election_id        UUID        NOT NULL REFERENCES elections,
    voter_key          TEXT        NOT NULL,
    national_id_masked TEXT        NOT NULL,
    added_by           TEXT        NOT NULL,
    added_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (election_id, voter_key)
);

-- 2. The simulated trustees' secret key shares, sealed (AES-256-GCM) with a key
--    derived from the pepper, so elections can be counted automatically after
--    they close, even across restarts. This is the prototype's stand-in for
--    real trustees, who would keep their shares offline (TrusteeCli).
CREATE TABLE trustee_secret_shares (
    election_id UUID  NOT NULL REFERENCES elections,
    trustee_idx INT   NOT NULL CHECK (trustee_idx >= 1),
    sealed      BYTEA NOT NULL,
    PRIMARY KEY (election_id, trustee_idx)
);

GRANT SELECT, INSERT, DELETE ON in_person_voters      TO voting_app;  -- DELETE: an admin removes a wrong entry
GRANT SELECT, INSERT         ON trustee_secret_shares TO voting_app;
GRANT USAGE, SELECT ON SEQUENCE in_person_voters_id_seq TO voting_app;
