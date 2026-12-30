-- Only pseudonymous installation hashes, version and activity timestamps.
-- A revoked hash has no version or activity data and expires after 35 days.
CREATE TABLE IF NOT EXISTS installs (
    id_hash TEXT PRIMARY KEY NOT NULL,
    version TEXT NOT NULL,
    last_seen INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS installs_last_seen ON installs(last_seen);

CREATE TABLE IF NOT EXISTS activity_days (
    id_hash TEXT NOT NULL,
    utc_day INTEGER NOT NULL,
    version TEXT NOT NULL,
    last_seen INTEGER NOT NULL,
    PRIMARY KEY (id_hash, utc_day)
);
CREATE INDEX IF NOT EXISTS activity_days_day ON activity_days(utc_day);

CREATE TABLE IF NOT EXISTS revoked (
    id_hash TEXT PRIMARY KEY NOT NULL,
    expires_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS revoked_expiry ON revoked(expires_at);
