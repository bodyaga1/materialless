-- Separate transfer overlay. Never changes the offline owner's signed catalogue.
CREATE TABLE IF NOT EXISTS ml_seal_transfer_head (
    singleton INTEGER PRIMARY KEY CHECK(singleton = 1),
    revision INTEGER NOT NULL,
    digest TEXT NOT NULL CHECK(length(digest) = 64),
    version INTEGER NOT NULL CHECK(version > 0)
);
CREATE TABLE IF NOT EXISTS ml_seal_transfer_origins (
    asset TEXT PRIMARY KEY,
    origin INTEGER NOT NULL CHECK(origin > 0 AND origin < 4503599627370496),
    caption TEXT NOT NULL CHECK(length(caption) <= 100),
    kind TEXT NOT NULL CHECK(kind IN ('Orbit','GuitarYui','GuitarMio','GuitarAzusa')),
    serial INTEGER NOT NULL CHECK(serial BETWEEN 1 AND 999999999),
    UNIQUE(kind, serial),
    UNIQUE(origin, kind)
);
CREATE TABLE IF NOT EXISTS ml_seal_transfer_ledger (
    asset TEXT PRIMARY KEY,
    origin INTEGER NOT NULL CHECK(origin > 0 AND origin < 4503599627370496),
    caption TEXT NOT NULL CHECK(length(caption) <= 100),
    kind TEXT NOT NULL CHECK(kind IN ('Orbit','GuitarYui','GuitarMio','GuitarAzusa')),
    holder INTEGER NOT NULL CHECK(holder > 0 AND holder < 4503599627370496),
    sequence INTEGER NOT NULL CHECK(sequence > 0),
    invalidated INTEGER NOT NULL DEFAULT 0 CHECK(invalidated IN (0,1))
);
CREATE UNIQUE INDEX IF NOT EXISTS ml_seal_transfer_one_kind ON ml_seal_transfer_ledger(holder, kind) WHERE invalidated = 0;
CREATE VIEW IF NOT EXISTS ml_seal_transfer_effective AS
SELECT o.asset, o.origin, o.caption, o.kind, o.serial,
    COALESCE(l.holder, o.origin) AS holder, COALESCE(l.sequence, 0) AS sequence
FROM ml_seal_transfer_origins o
LEFT JOIN ml_seal_transfer_ledger l ON l.asset = o.asset
WHERE l.asset IS NULL OR l.invalidated = 0;

CREATE TABLE IF NOT EXISTS ml_seal_transfer_offers (
    id TEXT PRIMARY KEY CHECK(length(id) = 36),
    asset TEXT NOT NULL,
    caption TEXT NOT NULL CHECK(length(caption) <= 100),
    sender INTEGER NOT NULL,
    sender_session TEXT NOT NULL CHECK(length(sender_session) = 64),
    recipient INTEGER NOT NULL CHECK(recipient <> sender),
    sequence INTEGER NOT NULL CHECK(sequence >= 0),
    state TEXT NOT NULL DEFAULT 'pending' CHECK(state IN ('pending','accepted','declined','cancelled','expired')),
    created_at INTEGER NOT NULL,
    expires_at INTEGER NOT NULL CHECK(expires_at > created_at),
    decided_at INTEGER
);
CREATE UNIQUE INDEX IF NOT EXISTS ml_seal_transfer_one_pending ON ml_seal_transfer_offers(asset) WHERE state = 'pending';
CREATE INDEX IF NOT EXISTS ml_seal_transfer_sender ON ml_seal_transfer_offers(sender, created_at DESC);
CREATE INDEX IF NOT EXISTS ml_seal_transfer_recipient ON ml_seal_transfer_offers(recipient, created_at DESC);
CREATE TABLE IF NOT EXISTS ml_seal_transfer_rate (
    actor INTEGER PRIMARY KEY,
    minute INTEGER NOT NULL,
    attempts INTEGER NOT NULL
);

-- Acceptance and ownership change are literally one database statement. A replay
-- has OLD.state=accepted and no effect, and a competing accept cannot see a stale
-- holder/sequence. No recipient gets two seals of the same kind.
CREATE TRIGGER IF NOT EXISTS ml_seal_transfer_accept
BEFORE UPDATE OF state ON ml_seal_transfer_offers
WHEN NEW.state = 'accepted' AND OLD.state = 'pending'
BEGIN
    SELECT CASE WHEN NEW.decided_at IS NULL OR NEW.decided_at >= OLD.expires_at
        OR NOT EXISTS (SELECT 1 FROM sessions WHERE token_hash=OLD.sender_session AND telegram_user_id=OLD.sender)
        OR NOT EXISTS (
            SELECT 1 FROM ml_seal_transfer_effective e
            WHERE e.asset = OLD.asset AND e.holder = OLD.sender AND e.sequence = OLD.sequence
                AND e.caption = OLD.caption
        )
        OR EXISTS (
            SELECT 1 FROM ml_seal_transfer_effective e JOIN ml_seal_transfer_effective owned ON owned.kind = e.kind
            WHERE e.asset = OLD.asset AND owned.holder = OLD.recipient
        )
        OR ((SELECT COUNT(*) FROM ml_seal_transfer_ledger) >= 300
            AND NOT EXISTS (SELECT 1 FROM ml_seal_transfer_ledger WHERE asset = OLD.asset))
        THEN RAISE(ABORT, 'seal_transfer_unavailable') END;
    INSERT INTO ml_seal_transfer_ledger(asset, origin, caption, kind, holder, sequence)
        SELECT asset, origin, caption, kind, OLD.recipient, sequence + 1
        FROM ml_seal_transfer_effective WHERE asset = OLD.asset
        ON CONFLICT(asset) DO UPDATE SET holder = excluded.holder, sequence = excluded.sequence;
    UPDATE ml_seal_transfer_head SET version = version + 1 WHERE singleton = 1;
END;
