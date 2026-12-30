-- New Year 2027 issuance is append-only. Serial #0001 was already signed by the
-- offline catalogue owner on 2026-12-28 and must not be reissued to anyone.
CREATE TABLE IF NOT EXISTS ml_new_year_claims (
    serial INTEGER PRIMARY KEY AUTOINCREMENT CHECK(serial BETWEEN 1 AND 999999999),
    telegram_user_id INTEGER NOT NULL UNIQUE CHECK(telegram_user_id > 0 AND telegram_user_id < 4503599627370496),
    issued_on TEXT NOT NULL CHECK(
        (serial = 1 AND telegram_user_id = 5714769221 AND issued_on = '2026-12-28')
        OR (serial >= 2 AND issued_on BETWEEN '2026-12-31' AND '2027-01-14')
    )
);
INSERT OR IGNORE INTO ml_new_year_claims (serial, telegram_user_id, issued_on)
    VALUES (1, 5714769221, '2026-12-28');

-- Publication cursor is assigned only once a signature exists. A slow or
-- interrupted claim cannot disappear behind a client's incremental cursor.
CREATE TABLE IF NOT EXISTS ml_new_year_publications (
    cursor INTEGER PRIMARY KEY AUTOINCREMENT,
    serial INTEGER NOT NULL UNIQUE REFERENCES ml_new_year_claims(serial) CHECK(serial >= 2),
    signature TEXT NOT NULL CHECK(length(signature) BETWEEN 1 AND 104)
);
