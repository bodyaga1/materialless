-- Independent, opt-in public presentation. Not a grant of Telegram Premium or seal ownership.
CREATE TABLE IF NOT EXISTS ml_profile_designs (
    telegram_user_id INTEGER PRIMARY KEY,
    design_style INTEGER NOT NULL CHECK(design_style BETWEEN 0 AND 4194303),
    design_shape INTEGER NOT NULL CHECK(design_shape BETWEEN 0 AND 53),
    design_frame INTEGER NOT NULL CHECK(design_frame BETWEEN 0 AND 2147483647),
    design_crop INTEGER NOT NULL CHECK(design_crop BETWEEN 0 AND 8120600),
    design_palette INTEGER NOT NULL CHECK(design_palette IN (0, 1)),
    design_hide_star INTEGER NOT NULL CHECK(design_hide_star IN (0, 1))
);
