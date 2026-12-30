-- Existing campaign databases only: run the ENTIRE file as one transactional
-- D1 migration, never statement by statement. D1 owns BEGIN/COMMIT and FK checks.
-- Copy both related tables before replacing either, keeping original keys, issue
-- dates, signatures, publication cursors and even their AUTOINCREMENT high-water
-- marks. The #0001 reservation is a copied row, not a new allocation.
CREATE TABLE ml_new_year_claims_extended (
    serial INTEGER PRIMARY KEY AUTOINCREMENT CHECK(serial BETWEEN 1 AND 999999999),
    telegram_user_id INTEGER NOT NULL UNIQUE CHECK(telegram_user_id > 0 AND telegram_user_id < 4503599627370496),
    issued_on TEXT NOT NULL CHECK(
        (serial = 1 AND telegram_user_id = 5714769221 AND issued_on = '2026-12-28')
        OR (serial >= 2 AND issued_on BETWEEN '2026-12-31' AND '2027-01-14')
    )
);
INSERT INTO ml_new_year_claims_extended (serial, telegram_user_id, issued_on)
    SELECT serial, telegram_user_id, issued_on FROM ml_new_year_claims;

CREATE TABLE ml_new_year_publications_extended (
    cursor INTEGER PRIMARY KEY AUTOINCREMENT,
    serial INTEGER NOT NULL UNIQUE REFERENCES ml_new_year_claims_extended(serial) CHECK(serial >= 2),
    signature TEXT NOT NULL CHECK(length(signature) BETWEEN 1 AND 104)
);
INSERT INTO ml_new_year_publications_extended (cursor, serial, signature)
    SELECT cursor, serial, signature FROM ml_new_year_publications;

-- An allocated number or publication cursor must not be reused, even if its
-- previous high-water mark was greater than the largest surviving row.
INSERT INTO sqlite_sequence (name, seq)
    SELECT 'ml_new_year_claims_extended', seq FROM sqlite_sequence
    WHERE name = 'ml_new_year_claims'
        AND NOT EXISTS (SELECT 1 FROM sqlite_sequence WHERE name = 'ml_new_year_claims_extended');
UPDATE sqlite_sequence SET seq = MAX(seq, COALESCE(
    (SELECT seq FROM sqlite_sequence WHERE name = 'ml_new_year_claims'), seq))
    WHERE name = 'ml_new_year_claims_extended';
INSERT INTO sqlite_sequence (name, seq)
    SELECT 'ml_new_year_publications_extended', seq FROM sqlite_sequence
    WHERE name = 'ml_new_year_publications'
        AND NOT EXISTS (SELECT 1 FROM sqlite_sequence WHERE name = 'ml_new_year_publications_extended');
UPDATE sqlite_sequence SET seq = MAX(seq, COALESCE(
    (SELECT seq FROM sqlite_sequence WHERE name = 'ml_new_year_publications'), seq))
    WHERE name = 'ml_new_year_publications_extended';
-- INSERT ... SELECT on a never-used empty table can create a synthetic seq=0;
-- preserve the original absence too, without touching any nonzero watermark.
DELETE FROM sqlite_sequence
    WHERE name = 'ml_new_year_publications_extended' AND seq = 0
        AND NOT EXISTS (SELECT 1 FROM sqlite_sequence WHERE name = 'ml_new_year_publications');

-- Drop the copied child first; the new child still references its new parent.
-- SQLite updates that foreign-key reference on rename. FK validation stays ON.
DROP TABLE ml_new_year_publications;
DROP TABLE ml_new_year_claims;
ALTER TABLE ml_new_year_claims_extended RENAME TO ml_new_year_claims;
ALTER TABLE ml_new_year_publications_extended RENAME TO ml_new_year_publications;
