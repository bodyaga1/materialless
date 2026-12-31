-- Public presentation preference only. The signed badge catalogue remains the sole issuer.
CREATE TABLE IF NOT EXISTS ml_seal_preferences (
    telegram_user_id INTEGER PRIMARY KEY,
    caption TEXT CHECK(length(caption) <= 100),
    profile_captions TEXT CHECK(length(profile_captions) <= 400)
);

-- Independent nickname visibility. Re-applying this schema preserves existing preferences.
CREATE TABLE IF NOT EXISTS ml_seal_name_visibility (
    telegram_user_id INTEGER PRIMARY KEY,
    hidden INTEGER NOT NULL CHECK(hidden IN (0, 1))
);
