import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { createPublicKey, verify } from "node:crypto";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";

const source = readFileSync(new URL("./worker.js", import.meta.url), "utf8");
const { default: worker } = await import("data:text/javascript;base64," + Buffer.from(source).toString("base64"));
const schema = readFileSync(new URL("./new-year-2027.sql", import.meta.url), "utf8");
const start = Date.parse("2026-12-31T00:00:00Z");
const end = Date.parse("2027-01-15T00:00:00Z");
const previousSchema = schema.replace("2027-01-14", "2027-01-07");
const migration = readFileSync(new URL("./new-year-migrations/0001_extend_to_january_14.sql", import.meta.url), "utf8");
const legacy = 5714769221;

async function setup(initialSchema = schema) {
    const sqlite = new DatabaseSync(":memory:");
    sqlite.exec("CREATE TABLE sessions (token_hash TEXT, telegram_user_id INTEGER)");
    sqlite.exec(initialSchema);
    sqlite.exec(initialSchema);
    const DB = {
        prepare(query) {
            return { bind(...args) {
                return {
                    async run() { return { meta: sqlite.prepare(query).run(...args) }; },
                    async first() { return sqlite.prepare(query).get(...args); },
                    async all() { return { results: sqlite.prepare(query).all(...args) }; }
                };
            } };
        }
    };
    for (const id of [10, 11, 12, 13, 14, legacy]) {
        const hash = Buffer.from(await crypto.subtle.digest("SHA-256", new TextEncoder().encode("test-token-" + id))).toString("hex");
        sqlite.prepare("INSERT INTO sessions VALUES (?, ?)").run(hash, id);
    }
    const keys = await crypto.subtle.generateKey({ name: "ECDSA", namedCurve: "P-256" }, true, ["sign", "verify"]);
    const env = {
        DB,
        NEW_YEAR_ISSUER_PKCS8: Buffer.from(await crypto.subtle.exportKey("pkcs8", keys.privateKey)).toString("base64")
    };
    const publicKey = createPublicKey({
        key: Buffer.from(await crypto.subtle.exportKey("spki", keys.publicKey)),
        type: "spki", format: "der"
    });
    function signatureValid(grant) {
        const message = ["materialless-new-year-2027-v1", grant.telegram_user_id, grant.serial, grant.issued_on].join("\n");
        return verify("sha256", Buffer.from(message, "utf8"), publicKey, Buffer.from(grant.signature, "base64"));
    }
    async function call(path, id = 0, body) {
        const response = await worker.fetch(new Request("https://worker.test/v1/seals/" + path, {
            method: body === undefined ? "GET" : "POST",
            headers: id ? { Authorization: "Bearer test-token-" + id } : {},
            body: body === undefined ? undefined : JSON.stringify(body)
        }), env);
        return { status: response.status, ...(await response.json()) };
    }
    return { sqlite, env, call, signatureValid };
}

test("UTC boundaries, verified accounts, one immutable unique number, valid Android DER signature", async t => {
    const { sqlite, env, call, signatureValid } = await setup();
    let time = start - 1;
    t.mock.method(Date, "now", () => time);
    const initialStatus = await call("new-year");
    assert.equal(initialStatus.starts_at, start);
    assert.equal(initialStatus.ends_at, end);
    assert.equal((await call("new-year/claim", 10, {})).error, "campaign_closed");
    assert.equal(sqlite.prepare("SELECT COUNT(*) AS n FROM ml_new_year_claims").get().n, 1);
    time = start;
    assert.equal((await call("new-year/claim", 0, {})).status, 401);
    assert.equal((await call("new-year/claim", 10, { owner: 11 })).status, 400);
    assert.equal((await call("new-year/claim", legacy, {})).error, "already_owned");
    const key = env.NEW_YEAR_ISSUER_PKCS8;
    delete env.NEW_YEAR_ISSUER_PKCS8;
    assert.equal((await call("new-year/claim", 10, {})).status, 503);
    assert.equal(sqlite.prepare("SELECT COUNT(*) AS n FROM ml_new_year_claims").get().n, 1);
    env.NEW_YEAR_ISSUER_PKCS8 = "not-a-key";
    assert.equal((await call("new-year/claim", 10, {})).status, 503);
    assert.equal(sqlite.prepare("SELECT COUNT(*) AS n FROM ml_new_year_claims").get().n, 1);
    env.NEW_YEAR_ISSUER_PKCS8 = key;
    const replies = await Promise.all([10, 10, 11, 10, 11].map(id => call("new-year/claim", id, {})));
    const rows = replies.map(r => {
        assert.equal(r.status, 200); assert.ok(signatureValid(r.grant)); return r.grant;
    });
    assert.equal(new Set(rows.filter(r => r.telegram_user_id === 10).map(r => r.serial)).size, 1);
    assert.equal(new Set(rows.filter(r => r.telegram_user_id === 11).map(r => r.serial)).size, 1);
    assert.deepEqual([...new Set(rows.map(r => r.serial))].sort(), [2, 3]);
    assert.ok(rows.every(r => r.issued_on === "2026-12-31"));
    assert.deepEqual(rows[0], rows[1]);
    assert.equal(signatureValid({ ...rows[0], telegram_user_id: 12 }), false);
    assert.equal(signatureValid({ ...rows[0], serial: 99 }), false);
    assert.equal(signatureValid({ ...rows[0], issued_on: "2027-01-01" }), false);
    time = end - 1;
    const last = await call("new-year/claim", 12, {});
    assert.equal(last.grant.issued_on, "2027-01-14");
    assert.equal(last.grant.serial, 4);
    time = end;
    assert.equal((await call("new-year/claim", 13, {})).error, "campaign_closed");
    assert.deepEqual((await call("new-year/claim", 10, {})).grant, rows[0]);
    delete env.NEW_YEAR_ISSUER_PKCS8;
    assert.deepEqual((await call("new-year/claim", 10, {})).grant, rows[0]);
    const catalogue = await call("new-year");
    assert.equal(catalogue.grants.length, 3);
    assert.ok(catalogue.grants.every(signatureValid));
    assert.equal(catalogue.grants.some(g => g.serial === 1), false);
    assert.equal((await call("new-year?after=-1")).status, 400);
});

test("interrupted earlier allocation can publish later without falling behind the incremental cursor", async t => {
    const { sqlite, call, signatureValid } = await setup();
    let time = start;
    t.mock.method(Date, "now", () => time);
    // Simulate process interruption between durable allocation and signing.
    sqlite.prepare("INSERT INTO ml_new_year_claims (telegram_user_id, issued_on) VALUES (?, ?)").run(10, "2026-12-31");
    const second = (await call("new-year/claim", 11, {})).grant;
    assert.equal(second.serial, 3);
    assert.equal(second.cursor, 1);
    assert.equal((await call("new-year")).grants.length, 1);
    time = end + 1000;
    const recovered = (await call("new-year/claim", 10, {})).grant;
    assert.equal(recovered.serial, 2);
    assert.equal(recovered.cursor, 2);
    assert.ok(signatureValid(recovered));
    assert.deepEqual((await call("new-year?after=1")).grants, [recovered]);
    assert.equal((await call("new-year?after=2")).grants.length, 0);
});

test("public grant pages follow publication order and never expose unsigned allocations", async () => {
    const { sqlite, call } = await setup();
    sqlite.exec("BEGIN");
    for (let id = 2000; id < 2152; id++) {
        const { lastInsertRowid: serial } = sqlite.prepare("INSERT INTO ml_new_year_claims (telegram_user_id, issued_on) VALUES (?, ?)").run(id, "2027-01-02");
        if (id !== 2001) sqlite.prepare("INSERT INTO ml_new_year_publications (serial, signature) VALUES (?, ?)").run(serial, "fixture");
    }
    sqlite.exec("COMMIT");
    const first = await call("new-year");
    assert.equal(first.grants.length, 150);
    assert.equal(first.grants.some(g => g.telegram_user_id === 2001), false);
    assert.equal(first.after, first.grants.at(-1).cursor);
    const second = await call("new-year?after=" + first.after);
    assert.equal(second.grants.length, 1);
    assert.equal(second.after, null);
});


function campaignSnapshot(sqlite) {
    return {
        claims: sqlite.prepare("SELECT * FROM ml_new_year_claims ORDER BY serial").all(),
        publications: sqlite.prepare("SELECT * FROM ml_new_year_publications ORDER BY cursor").all(),
        sequence: sqlite.prepare("SELECT name, seq FROM sqlite_sequence WHERE name IN ('ml_new_year_claims','ml_new_year_publications') ORDER BY name").all()
    };
}

test("existing January 7 schema extends atomically preserving signed rows, pending claims, reservation and sequence gaps", async t => {
    const { sqlite, call, signatureValid } = await setup(previousSchema);
    let time = start;
    t.mock.method(Date, "now", () => time);
    const original = (await call("new-year/claim", 10, {})).grant;
    assert.ok(signatureValid(original));
    sqlite.prepare("INSERT INTO ml_new_year_claims (telegram_user_id, issued_on) VALUES (?, ?)").run(11, "2027-01-07");
    // Fixture-only gaps simulate historical allocated IDs or conflict retries.
    sqlite.prepare("INSERT INTO ml_new_year_claims (serial, telegram_user_id, issued_on) VALUES (?, ?, ?)").run(20, 999, "2027-01-07");
    sqlite.prepare("INSERT INTO ml_new_year_publications (cursor, serial, signature) VALUES (?, ?, ?)").run(30, 20, "fixture");
    sqlite.exec("DELETE FROM ml_new_year_publications WHERE cursor = 30; DELETE FROM ml_new_year_claims WHERE serial = 20");
    assert.throws(() => sqlite.prepare("INSERT INTO ml_new_year_claims (telegram_user_id, issued_on) VALUES (?, ?)").run(12, "2027-01-08"));
    const before = campaignSnapshot(sqlite);
    assert.deepEqual(before.sequence.map(r => [r.name, r.seq]), [["ml_new_year_claims", 20], ["ml_new_year_publications", 30]]);
    sqlite.exec("BEGIN");
    sqlite.exec(migration);
    sqlite.exec("COMMIT");
    assert.deepEqual(campaignSnapshot(sqlite), before);
    assert.deepEqual(sqlite.prepare("PRAGMA foreign_key_check").all(), []);
    assert.equal(sqlite.prepare("PRAGMA foreign_key_list(ml_new_year_publications)").get().table, "ml_new_year_claims");
    assert.ok(sqlite.prepare("SELECT sql FROM sqlite_schema WHERE name='ml_new_year_claims'").get().sql.includes("2027-01-14"));
    assert.deepEqual((await call("new-year/claim", 10, {})).grant, original);
    assert.equal((await call("new-year/claim", legacy, {})).error, "already_owned");
    time = Date.parse("2027-01-08T00:00:00Z");
    const extended = (await call("new-year/claim", 12, {})).grant;
    assert.equal(extended.serial, 21);
    assert.equal(extended.cursor, 31);
    assert.equal(extended.issued_on, "2027-01-08");
    assert.ok(signatureValid(extended));
    time = end - 1;
    const finalDay = (await call("new-year/claim", 13, {})).grant;
    assert.equal(finalDay.issued_on, "2027-01-14");
    assert.ok(signatureValid(finalDay));
    time = end;
    assert.equal((await call("new-year/claim", 14, {})).error, "campaign_closed");
    const recovered = (await call("new-year/claim", 11, {})).grant;
    assert.equal(recovered.serial, 3);
    assert.equal(recovered.cursor, 33);
    assert.ok(signatureValid(recovered));
    assert.deepEqual((await call("new-year?after=32")).grants, [recovered]);
    assert.throws(() => sqlite.prepare("INSERT INTO ml_new_year_claims (telegram_user_id, issued_on) VALUES (?, ?)").run(14, "2027-01-15"));
    assert.throws(() => sqlite.prepare("INSERT INTO ml_new_year_publications (serial, signature) VALUES (?, ?)").run(9999, "no claim"));
});

test("migration rolls back all replacements on failure and works on an empty publication ledger", async () => {
    const { sqlite } = await setup(previousSchema);
    const before = campaignSnapshot(sqlite);
    sqlite.exec("BEGIN");
    assert.throws(() => sqlite.exec(migration + "\nINSERT INTO missing_table VALUES(1);"));
    sqlite.exec("ROLLBACK");
    assert.deepEqual(campaignSnapshot(sqlite), before);
    assert.ok(sqlite.prepare("SELECT sql FROM sqlite_schema WHERE name='ml_new_year_claims'").get().sql.includes("2027-01-07"));
    sqlite.exec("BEGIN");
    sqlite.exec(migration);
    sqlite.exec("COMMIT");
    assert.deepEqual(campaignSnapshot(sqlite), before);
    assert.deepEqual(sqlite.prepare("PRAGMA foreign_key_check").all(), []);
    const inserted = sqlite.prepare("INSERT INTO ml_new_year_claims (telegram_user_id, issued_on) VALUES (?, ?)").run(10, "2027-01-14");
    assert.equal(inserted.lastInsertRowid, 2);
    assert.equal(sqlite.prepare("INSERT INTO ml_new_year_publications (serial, signature) VALUES (?, ?)").run(2, "fixture").lastInsertRowid, 1);
    assert.throws(() => sqlite.prepare("INSERT INTO ml_new_year_claims (telegram_user_id, issued_on) VALUES (?, ?)").run(11, "2027-01-15"));
});
