-- =============================================================================
-- V5: election types, areas above the municipality, the voter's name, and
-- removal of the cast-or-audit ballot check.
-- =============================================================================

-- What kind of election this is. It decides which areas it can have contests in
-- (municipalities, regions, or the whole country) and which contests:
--   LOCAL      Местни избори: mayor and council, per municipality
--   MAYOR      Избори за кмет, per municipality
--   COUNCIL    Избори за общински съвет, per municipality
--   PARLIAMENT Избори за Народно събрание, per region (МИР)
--   PRESIDENT  Избори за президент, whole country
--   EUROPEAN   Избори за Европейски парламент, whole country
-- Existing elections become LOCAL, which matches what they could hold before.
ALTER TABLE elections ADD COLUMN kind TEXT NOT NULL DEFAULT 'LOCAL'
    CONSTRAINT election_kind_known
    CHECK (kind IN ('LOCAL', 'MAYOR', 'COUNCIL', 'PARLIAMENT', 'PRESIDENT', 'EUROPEAN'));

-- A municipality belongs to a region. A voter's ballot shows the contests of
-- their municipality, of the regions above it, and of the whole country.
ALTER TABLE districts ADD COLUMN parent_id TEXT REFERENCES districts;
ALTER TABLE districts ADD CONSTRAINT district_not_its_own_parent CHECK (parent_id IS DISTINCT FROM id);

-- The whole country, for presidential and European elections.
INSERT INTO districts (id, name, kind) VALUES ('BG', 'Република България', 'COUNTRY') ON CONFLICT DO NOTHING;

-- The name from the voter's eID certificate, shown on the page after login.
-- Lives only as long as the session.
ALTER TABLE sessions ADD COLUMN display_name TEXT CHECK (length(display_name) <= 200);

-- The cast-or-audit ballot check is removed from the product.
DROP TABLE audited_ballots;
