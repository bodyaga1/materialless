-- Optional ordered showcase, separate from equipped badges and signed ownership.
CREATE TABLE IF NOT EXISTS ml_seal_showcases (
    telegram_user_id INTEGER PRIMARY KEY,
    rows INTEGER NOT NULL CHECK(rows IN (1, 2)),
    hidden INTEGER NOT NULL DEFAULT 0 CHECK(hidden IN (0, 1)),
    orbit INTEGER NOT NULL DEFAULT 0 CHECK(orbit IN (0, 1)),
    captions TEXT NOT NULL CHECK(length(captions) <= 800)
);

-- Independent avatar orbit choice. Missing row = legacy showcase selection;
-- an explicit [] means no flying seals. The idempotent extension does not
-- overwrite existing showcases and old clients never change this table.
CREATE TABLE IF NOT EXISTS ml_seal_orbit_choices (
    telegram_user_id INTEGER PRIMARY KEY,
    captions TEXT NOT NULL CHECK(length(captions) <= 800)
);
