-- Test citizens added by an administrator in test mode (voting.mock-eid.enabled):
-- people in the population register who also get a test eID card. The mock eID
-- keeps cards in memory, so at every start the card of each person here is
-- issued again.
--
-- The PIN is kept in plain text on purpose: it is a made-up PIN for a made-up
-- card, and the test-mode login page shows it anyway. This table stays empty
-- when the app runs with a real eID provider.
CREATE TABLE test_citizens (
    national_id TEXT        PRIMARY KEY REFERENCES citizens (national_id) ON DELETE CASCADE,
    name        TEXT        NOT NULL CHECK (length(name) BETWEEN 1 AND 200),
    pin         TEXT        NOT NULL CHECK (pin ~ '^[0-9]{4,8}$'),
    added_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

GRANT SELECT, INSERT, UPDATE, DELETE ON test_citizens TO voting_app;
