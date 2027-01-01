import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";

const source = readFileSync(new URL("./worker.js", import.meta.url), "utf8");
const { default: worker } = await import("data:text/javascript;base64," + Buffer.from(source).toString("base64"));

function database() {
    const sqlite = new DatabaseSync(":memory:");
    sqlite.exec("CREATE TABLE sessions (token_hash TEXT, telegram_user_id INTEGER)");
    const sealSchema = readFileSync(new URL("./seal-preferences.sql", import.meta.url), "utf8");
    sqlite.exec(sealSchema);
    sqlite.exec(sealSchema);
    const showcaseSchema = readFileSync(new URL("./seal-showcases.sql", import.meta.url), "utf8");
    sqlite.exec(showcaseSchema);
    sqlite.exec(showcaseSchema);
    const reactionsSchema = readFileSync(new URL("./reactions.sql", import.meta.url), "utf8");
    sqlite.exec(reactionsSchema);
    sqlite.exec(reactionsSchema);
    function statement(query, args) {
        return {
            async run() { return { meta: sqlite.prepare(query).run(...args) }; },
            async first() { return sqlite.prepare(query).get(...args); },
            async all() { return { results: sqlite.prepare(query).all(...args) }; },
        };
    }
    const DB = {
        prepare(query) { return { bind(...args) { return statement(query, args); }, ...statement(query, []) }; },
        async batch(statements) {
            sqlite.exec("BEGIN");
            try {
                const results = [];
                for (const statement of statements) results.push(await statement.all());
                sqlite.exec("COMMIT");
                return results;
            } catch (error) {
                sqlite.exec("ROLLBACK");
                throw error;
            }
        },
    };
    return { sqlite, DB };
}

async function setup() {
    const { sqlite, DB } = database();
    const tokens = [null, "one", "two", "three"];
    for (let id = 1; id < tokens.length; id++) {
        const hash = Buffer.from(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(tokens[id]))).toString("hex");
        sqlite.prepare("INSERT INTO sessions VALUES (?, ?)").run(hash, id);
    }
    async function call(path, id = 0, body, service = "seals") {
        const response = await worker.fetch(new Request("https://worker.test/v1/" + service + "/" + path, {
            method: body ? "POST" : "GET",
            headers: id ? { Authorization: "Bearer " + tokens[id] } : {},
            body: body && JSON.stringify(body),
        }), { DB });
        return { status: response.status, ...(await response.json()) };
    }
    return { sqlite, DB, call };
}

test("retired visual gift routes cannot read or mutate any database", async () => {
    const { call } = await setup();
    for (const [path, body] of [
        ["catalog", undefined], ["users/1", undefined], ["chat/2", undefined],
        ["me", undefined], ["operate", {kind: "mint", operation_id: "bad"}],
        ["give", {target: 2}],
    ]) {
        for (const account of [0, 1]) {
            assert.equal((await call(path, account, body, "gifts")).status, 404);
        }
    }
});

test("old visual gift bot actions are ignored but account linking is intact", async t => {
    const { sqlite, DB } = await setup();
    const env = { DB, TELEGRAM_WEBHOOK_SECRET: "test-secret", GIFT_ADMIN_TELEGRAM_ID: "2" };
    const replies = [];
    t.mock.method(globalThis, "fetch", async (url, options) => {
        assert.ok(url.endsWith("/sendMessage"));
        replies.push(JSON.parse(options.body));
        return Response.json({ ok: true });
    });
    function send(text, user = 2, secret = env.TELEGRAM_WEBHOOK_SECRET) {
        return worker.fetch(new Request("https://worker.test/telegram/webhook", {
            method: "POST",
            headers: { "X-Telegram-Bot-Api-Secret-Token": secret },
            body: JSON.stringify({ message: { text, message_id: 1, from: { id: user }, chat: { id: user, type: "private" } } }),
        }), env);
    }
    assert.equal((await send("/admin", 2, "wrong")).status, 403);
    for (const text of ["/admin", "Начислить баллы", "Создать серию", "Выдать лимитку", "Подтвердить old"]) {
        assert.equal((await send(text)).status, 200);
    }
    assert.equal(replies.length, 0);
    sqlite.exec("CREATE TABLE link_requests (code TEXT, telegram_user_id INTEGER, expires_at INTEGER, confirmed INTEGER)");
    sqlite.exec("INSERT INTO link_requests VALUES ('test-link', 2, unixepoch() + 300, 0)");
    await send("/start test-link", 2);
    assert.equal(sqlite.prepare("SELECT confirmed FROM link_requests").get().confirmed, 1);
    assert.equal(replies.at(-1).chat_id, 2);
});

test("local reactions are private to the two linked accounts and can be replaced or removed", async () => {
    const { call } = await setup();
    const message = "ab".repeat(32);
    const react = (peer, id, body) => call(String(peer), id, body, "reactions");

    assert.equal((await react(2, 0)).status, 401);
    assert.equal((await react(1, 1)).status, 400);
    assert.equal((await react(2, 1, { message, emoji: "9223372036854775808" })).status, 400);
    assert.equal((await react(2, 1, { message: "plain text", emoji: "5" })).status, 400);
    assert.equal((await react(2, 1, { message, emoji: "9223372036854775807", actor: 3 })).ok, true);
    assert.deepEqual((await react(1, 2)).reactions, [{ actor: 1, message, emoji: "9223372036854775807" }]);
    assert.deepEqual((await react(2, 3)).reactions, []);
    assert.deepEqual((await react(1, 3)).reactions, []);

    assert.equal((await react(2, 1, { message, emoji: "-19" })).ok, true);
    assert.equal((await react(1, 2, { message, emoji: "-19" })).ok, true);
    const both = (await react(1, 2)).reactions.sort((first, second) => first.actor - second.actor);
    assert.deepEqual(both, [{ actor: 1, message, emoji: "-19" }, { actor: 2, message, emoji: "-19" }]);
    assert.equal((await react(2, 1, { message, emoji: null })).ok, true);
    assert.equal((await react(2, 1, { message, emoji: null })).ok, true);
    assert.deepEqual((await react(1, 2)).reactions, [{ actor: 2, message, emoji: "-19" }]);
});

test("badge administration is advertised only to the authenticated owner", async () => {
    const { DB } = await setup();
    function capabilities(token, env = {}) {
        return worker.fetch(new Request("https://worker.test/v1/me/capabilities?telegram_user_id=2", {
            headers: token ? { Authorization: "Bearer " + token } : {},
        }), { DB, ...env });
    }

    assert.equal((await capabilities(null, { BADGE_ADMIN_TELEGRAM_ID: "2" })).status, 401);
    assert.deepEqual(await (await capabilities("two")).json(), { badge_admin: false });
    assert.deepEqual(await (await capabilities("one", { BADGE_ADMIN_TELEGRAM_ID: "2" })).json(), { badge_admin: false });
    const owner = await capabilities("two", { BADGE_ADMIN_TELEGRAM_ID: "2" });
    assert.equal(owner.headers.get("Cache-Control"), "no-store");
    assert.deepEqual(await owner.json(), { badge_admin: true });
});


test("seal preference is authenticated, account-bound, idempotent and public", async () => {
    const { call } = await setup();
    const cookie = "materialless Supporter #0001 · 2026-12-28";
    const tree = cookie + " · NewYear2027";
    assert.equal((await call("me", 0, { caption: tree }, "seals")).status, 401);
    assert.equal((await call("me", 1, { caption: tree, owner: 2 }, "seals")).status, 400);
    assert.equal((await call("me", 1, { caption: "fake" }, "seals")).status, 400);
    assert.equal((await call("me", 1, { caption: cookie }, "seals")).ok, true);
    assert.equal((await call("me", 1, { caption: tree }, "seals")).ok, true);
    assert.equal((await call("me", 1, { caption: tree }, "seals")).ok, true);
    assert.equal((await call("me", 2, { caption: cookie }, "seals")).ok, true);
    const orbit = cookie + " · Orbit";
    assert.equal((await call("me", 0, { profile: [cookie, tree, orbit] }, "seals")).status, 401);
    assert.equal((await call("me", 1, { profile: [cookie, tree, orbit, tree] }, "seals")).status, 400);
    assert.equal((await call("me", 1, { profile: [tree, tree] }, "seals")).status, 400);
    assert.equal((await call("me", 1, { profile: [cookie, tree, orbit] }, "seals")).ok, true);
    assert.equal((await call("me", 2, { profile: [] }, "seals")).ok, true);
    const all = await call("preferences", 0, null, "seals");
    assert.deepEqual(all.preferences.map(row => [row.telegram_user_id, row.caption]), [[1, tree], [2, cookie]]);
    assert.deepEqual(all.preferences.map(row => row.profile), [[cookie, tree, orbit], []]);
    assert.equal(all.after, null);
    assert.equal((await call("me", 1, { caption: orbit }, "seals")).ok, true);
    assert.deepEqual((await call("preferences", 0, null, "seals")).preferences[0].profile, [cookie, tree, orbit]);
    const next = await call("preferences?after=1", 0, null, "seals");
    assert.deepEqual(next.preferences.map(row => row.telegram_user_id), [2]);
    assert.equal((await call("preferences?after=-1", 0, null, "seals")).status, 400);
});

test("K-ON guitar choices stay account-bound, one kind each, and max four in profile", async () => {
    const { call } = await setup();
    const prefix = "materialless Supporter #0001 · 2026-12-29 · ";
    const guitars = ["GuitarYui", "GuitarMio", "GuitarAzusa"].map(kind => prefix + kind);
    assert.equal((await call("me", 0, { caption: guitars[0] }, "seals")).status, 401);
    assert.equal((await call("me", 1, { caption: guitars[1] }, "seals")).ok, true);
    assert.equal((await call("me", 1, { profile: guitars }, "seals")).ok, true);
    assert.equal((await call("me", 1, { profile: [guitars[0], guitars[0].replace("#0001", "#0002")] }, "seals")).status, 400);
    const four = [...guitars, prefix + "Orbit"];
    assert.equal((await call("me", 1, { profile: four }, "seals")).ok, true);
    assert.equal((await call("me", 1, { profile: [...four, prefix + "Pioneer"] }, "seals")).status, 400);
    assert.equal((await call("me", 2, { profile: [prefix + "Pioneer"] }, "seals")).ok, true);
    assert.equal((await call("me", 1, { caption: prefix + "GuitarFake" }, "seals")).status, 400);
    const all = await call("preferences", 0, null, "seals");
    // Legacy readers see a valid first-three prefix, new readers keep all four.
    assert.deepEqual(all.preferences.map(row => [row.telegram_user_id, row.caption, row.profile]), [[1, guitars[1], guitars], [2, null, [prefix + "Pioneer"]]]);
    const expanded = await call("preferences?profile_limit=4", 0, null, "seals");
    assert.deepEqual(expanded.preferences[0].profile, four);
    assert.equal((await call("me", 1, { caption: prefix + "Pioneer" }, "seals")).ok, true);
    assert.deepEqual((await call("preferences?profile_limit=4", 0, null, "seals")).preferences[0],
        { telegram_user_id: 1, caption: prefix + "Pioneer", profile: four });
});

test("Pioneer preference is authenticated and remains only a public presentation preference", async () => {
    const { call } = await setup();
    const prefix = "materialless Supporter #0001 · 2026-12-29 · ";
    const pioneer = prefix + "Pioneer";
    assert.equal((await call("me", 0, { caption: pioneer }, "seals")).status, 401);
    assert.equal((await call("me", 1, { caption: pioneer }, "seals")).ok, true);
    assert.equal((await call("me", 1, { profile: [pioneer, prefix + "GuitarMio", prefix + "Orbit"] }, "seals")).ok, true);
    assert.equal((await call("me", 1, { profile: [pioneer, pioneer.replace("#0001", "#0002")] }, "seals")).status, 400);
    assert.equal((await call("me", 1, { caption: pioneer, owner: 2 }, "seals")).status, 400);
    const all = await call("preferences", 0, null, "seals");
    assert.deepEqual(all.preferences.map(row => [row.telegram_user_id, row.caption, row.profile]), [[1,pioneer,[pioneer,prefix+"GuitarMio",prefix+"Orbit"]]]);
});


test("nickname visibility is owner-bound and independent of all collectible choices", async () => {
    const { call, sqlite } = await setup();
    const prefix = "materialless Supporter #0001 · 2026-12-29 · ";
    const main = prefix + "Orbit", second = prefix + "GuitarMio";
    assert.equal((await call("me", 0, { name_hidden: true }, "seals")).status, 401);
    for (const body of [{name_hidden: "true"}, {name_hidden: true, owner: 2}, {name_hidden: 1}])
        assert.equal((await call("me", 1, body, "seals")).status, 400);
    assert.equal((await call("me", 1, { caption: main }, "seals")).ok, true);
    assert.equal((await call("me", 1, { profile: [main, second] }, "seals")).ok, true);
    assert.equal((await call("showcases/me", 1, {rows: 1, captions: [second], orbit: true, orbit_captions: [main]}, "seals")).ok, true);
    assert.deepEqual(await call("me", 1, { name_hidden: true }, "seals"), {status:200,ok:true,name_hidden:true});
    // A user without previous preferences still appears in the paginated table.
    assert.equal((await call("me", 2, {name_hidden:true}, "seals")).ok, true);
    let response = await call("preferences?profile_limit=4&name_visibility=1", 0, null, "seals");
    assert.equal(response.name_visibility,true);
    assert.deepEqual(response.preferences,[
        {telegram_user_id:1,caption:main,profile:[main,second],name_hidden:true},
        {telegram_user_id:2,caption:null,profile:null,name_hidden:true}
    ]);
    // Old writes do not revert visibility or overwrite the showcase/orbit.
    assert.equal((await call("me", 1, {caption:second}, "seals")).ok,true);
    assert.equal((await call("me", 1, {profile:[second,main]}, "seals")).ok,true);
    assert.equal((await call("preferences?name_visibility=1",0,null,"seals")).preferences[0].name_hidden,true);
    assert.equal((await call("preferences",0,null,"seals")).preferences[0].name_hidden,undefined);
    assert.deepEqual(await call("me", 1, {name_hidden:false}, "seals"),{status:200,ok:true,name_hidden:false});
    response = await call("preferences?profile_limit=4&name_visibility=1",0,null,"seals");
    assert.deepEqual(response.preferences[0],{telegram_user_id:1,caption:second,profile:[second,main]});
    assert.equal(response.preferences[1].name_hidden,true);
    assert.deepEqual((await call("showcases?orbit_limit=8",0,null,"seals")).showcases[0].orbit_captions,[main]);
    assert.equal(sqlite.prepare("SELECT count(*) n FROM ml_seal_name_visibility").get().n,2);
});

test("four longest distinct seal captions and a full page fit existing storage and client response bounds", async () => {
    const { call, sqlite } = await setup();
    const prefix = "materialless Supporter #999999999 · 9999-12-31 · ";
    const four = ["SupporterDiamond", "SupporterSilver", "SupporterGold", "NewYear2027"].map(kind => prefix + kind);
    const encoded = JSON.stringify(four);
    assert.ok(encoded.length < 400);
    assert.equal((await call("me", 1, { profile: four }, "seals")).ok, true);
    // Existing schema, no migration: enough room even on the maximum 150-row page.
    const insert = sqlite.prepare("INSERT INTO ml_seal_preferences (telegram_user_id, caption, profile_captions) VALUES (?, ?, ?)");
    for (let i = 1; i <= 150; i++) insert.run(4500000000000000 + i, four[0], encoded);
    const page = await call("preferences?after=1&profile_limit=4", 0, null, "seals");
    assert.equal(page.preferences.length, 150);
    assert.ok(Buffer.byteLength(JSON.stringify({preferences: page.preferences, after: page.after}), "utf8") < 65536);
    assert.deepEqual(page.preferences.at(-1).profile, four);
    sqlite.exec("INSERT INTO ml_seal_name_visibility SELECT telegram_user_id, 1 FROM ml_seal_preferences");
    const hiddenPage = await call("preferences?after=1&profile_limit=4&name_visibility=1", 0, null, "seals");
    assert.equal(hiddenPage.preferences.length, 150);
    assert.ok(hiddenPage.preferences.every(row => row.name_hidden === true));
    assert.ok(Buffer.byteLength(JSON.stringify({preferences:hiddenPage.preferences,after:hiddenPage.after,name_visibility:true}),"utf8") < 65536);
});


test("corrupt historical profile choices do not break a whole public page", async () => {
    const { call, sqlite } = await setup();
    const caption = "materialless Supporter #0001 · 2026-12-29";
    await call("me", 1, { profile: [caption] }, "seals");
    const insert = sqlite.prepare("INSERT INTO ml_seal_preferences (telegram_user_id, caption, profile_captions) VALUES (?, ?, ?)");
    insert.run(2, caption, "{invalid");
    insert.run(3, caption, "{}");
    insert.run(4, caption, JSON.stringify([caption, caption]));
    const {preferences} = await call("preferences?profile_limit=4", 0, null, "seals");
    assert.deepEqual(preferences.map(row => row.profile), [[caption], null, null, null]);
    assert.deepEqual(preferences.slice(1).map(row => row.caption), [caption, caption, caption]);
});

test("zero and all supporter tiers are authenticated preferences, not grants", async () => {
    const { call } = await setup();
    const prefix = "materialless Supporter #0000 · 2026-12-29";
    const gold = prefix + " · SupporterGold", diamond = prefix + " · SupporterDiamond", silver = prefix + " · SupporterSilver";
    assert.equal((await call("me", 0, { caption: gold }, "seals")).status, 401);
    assert.equal((await call("me", 1, { caption: gold }, "seals")).ok, true);
    assert.equal((await call("me", 1, { profile: [diamond, gold, silver, prefix+" · Orbit"] }, "seals")).ok, true);
    assert.equal((await call("me", 1, { profile: [gold, gold.replace("#0000","#0001")] }, "seals")).status, 400);
    assert.equal((await call("me", 1, { caption: gold.replace("#0000","#00000") }, "seals")).status, 400);
    assert.equal((await call("preferences?profile_limit=4",0,null,"seals")).preferences[0].caption,gold);
    assert.equal((await call("me", 1, { caption: silver }, "seals")).ok, true);
    assert.deepEqual((await call("preferences?profile_limit=4",0,null,"seals")).preferences[0],
        {telegram_user_id:1, caption:silver, profile:[diamond,gold,silver,prefix+" · Orbit"]});
});

test("ordered showcase is account-bound, empty differs from absent, and equipped seals remain independent", async () => {
    const { call, sqlite } = await setup();
    const prefix = "materialless Supporter #0001 · 2026-12-29 · ";
    const seals = ["Orbit", "Pioneer", "GuitarMio", "GuitarYui", "GuitarAzusa", "SupporterDiamond", "SupporterGold", "SupporterSilver"].map(kind => prefix + kind);
    assert.deepEqual((await call("showcases", 0, null, "seals")).showcases, []);
    assert.equal((await call("showcases/me", 0, { rows: 1, captions: [seals[0]] }, "seals")).status, 401);
    assert.equal((await call("showcases/me", 1, { rows: 2, captions: seals, owner: 2 }, "seals")).status, 400);
    for (const body of [
        { rows: 0, captions: [] },
        { rows: "2", captions: [] },
        { rows: 1, captions: seals },
        { rows: 2, captions: [...seals, prefix + "NewYear2027"] },
        { rows: 2, captions: [seals[0], seals[0].replace("#0001", "#0002")] },
        { rows: 2, captions: [seals[0] + "\n"] },
        { rows: 2, captions: {} },
    ]) assert.equal((await call("showcases/me", 1, body, "seals")).status, 400);
    assert.equal((await call("me", 1, { profile: [seals[1], seals[0]] }, "seals")).ok, true);
    assert.equal((await call("me", 1, { caption: seals[1] }, "seals")).ok, true);
    const reverse = [...seals].reverse();
    assert.deepEqual(await call("showcases/me", 1, { rows: 2, captions: reverse }, "seals"),
        { status: 200, ok: true, rows: 2, captions: reverse, hidden: false, orbit: false });
    assert.equal((await call("showcases/me", 2, { rows: 1, captions: [] }, "seals")).ok, true);
    assert.deepEqual((await call("showcases", 0, null, "seals")).showcases,
        [{telegram_user_id: 1, rows: 2, captions: reverse, hidden: false, orbit: false}, {telegram_user_id: 2, rows: 1, captions: [], hidden: false, orbit: false}]);
    assert.deepEqual((await call("preferences?profile_limit=4", 0, null, "seals")).preferences,
        [{telegram_user_id: 1, caption: seals[1], profile: [seals[1], seals[0]]}]);
    // Malformed historical preference stays hidden, not converted to default "all".
    sqlite.prepare("INSERT INTO ml_seal_showcases (telegram_user_id, rows, captions) VALUES (?, ?, ?)").run(3, 2, "{");
    assert.deepEqual((await call("showcases?after=2", 0, null, "seals")).showcases,
        [{telegram_user_id: 3, rows: 2, captions: [], hidden: true, orbit: false}]);
});

test("showcase pages fit Android response bounds even with all long captions", async () => {
    const { call, sqlite } = await setup();
    const prefix = "materialless Supporter #999999999 · 9999-12-31 · ";
    const eight = ["Orbit", "Pioneer", "GuitarMio", "GuitarYui", "GuitarAzusa", "SupporterDiamond", "SupporterGold", "SupporterSilver"].map(kind => prefix + kind);
    const insert = sqlite.prepare("INSERT INTO ml_seal_showcases (telegram_user_id, rows, captions) VALUES (?, ?, ?)");
    for (let i = 1; i <= 61; i++) insert.run(4500000000000000 + i, 2, JSON.stringify(eight));
    const page = await call("showcases?after=0", 0, null, "seals");
    assert.equal(page.showcases.length, 60);
    assert.ok(Buffer.byteLength(JSON.stringify({ showcases: page.showcases, after: page.after }), "utf8") < 65536);
    assert.equal(page.after, 4500000000000060);
    const last = await call("showcases?after=" + page.after, 0, null, "seals");
    assert.deepEqual(last.showcases, [{ telegram_user_id: 4500000000000061, rows: 2, captions: eight, hidden: false, orbit: false }]);
    assert.equal(last.after, null);
});

test("showcase visibility is explicit, account-bound and does not erase ordered selections", async () => {
    const { call } = await setup();
    const prefix = "materialless Supporter #0001 · 2026-12-29 · ";
    const selected = [prefix+"GuitarMio", prefix+"Orbit"];
    assert.equal((await call("showcases/me", 0, { rows: 1, captions: selected, hidden: true }, "seals")).status, 401);
    assert.equal((await call("showcases/me", 1, { rows: 1, captions: selected, hidden: "true" }, "seals")).status, 400);
    assert.equal((await call("showcases/me", 1, { rows: 1, captions: selected, hidden: true, owner: 2 }, "seals")).status, 400);
    assert.deepEqual(await call("showcases/me", 1, { rows: 1, captions: selected, hidden: true }, "seals"),
        {status: 200, ok: true, rows: 1, captions: selected, hidden: true, orbit: false});
    assert.equal((await call("showcases/me", 2, { rows: 1, captions: selected, hidden: false, orbit: false }, "seals")).ok, true);
    assert.equal((await call("showcases/me", 1, { rows: 1, captions: selected }, "seals")).hidden, true);
    assert.deepEqual((await call("showcases", 0, null, "seals")).showcases,
        [{telegram_user_id: 1, rows: 1, captions: selected, hidden: true, orbit: false}, {telegram_user_id: 2, rows: 1, captions: selected, hidden: false, orbit: false}]);
    assert.deepEqual(await call("showcases/me", 1, { rows: 1, captions: selected, hidden: false }, "seals"),
        {status: 200, ok: true, rows: 1, captions: selected, hidden: false, orbit: false});
    assert.equal((await call("showcases", 0, null, "seals")).showcases[0].hidden, false);
});

test("avatar seal orbit is an independent opt-in, not ownership or showcase visibility", async () => {
    const { call } = await setup();
    const prefix = "materialless Supporter #0001 · 2026-12-29 · ";
    const selected = [prefix+"GuitarMio", prefix+"Orbit"];
    assert.equal((await call("showcases/me", 0, { rows: 1, captions: selected, orbit: true }, "seals")).status, 401);
    assert.equal((await call("showcases/me", 1, { rows: 1, captions: selected, orbit: 1 }, "seals")).status, 400);
    const set = await call("showcases/me", 1, { rows: 1, captions: selected, orbit: true, hidden: true }, "seals");
    assert.equal(set.orbit, true);
    assert.equal(set.hidden, true);
    assert.equal((await call("showcases/me", 1, { rows: 1, captions: selected, hidden: false }, "seals")).orbit, true);
    assert.equal((await call("showcases/me", 1, { rows: 1, captions: selected, orbit: false }, "seals")).orbit, false);
    assert.deepEqual((await call("showcases", 0, null, "seals")).showcases,
        [{telegram_user_id: 1, rows: 1, captions: selected, hidden: false, orbit: false}]);
});

test("Claude Orange is an independent numbered seal for profile and showcase", async () => {
    const { call } = await setup();
    const prefix = "materialless Supporter #0000 · 2026-12-29 · ";
    const claude = prefix + "ClaudeOrange";
    const other = prefix + "Orbit";
    assert.equal((await call("me", 1, { caption: claude }, "seals")).ok, true);
    assert.deepEqual(await call("showcases/me", 1, { rows: 1, captions: [claude, other], orbit: true }, "seals"),
        {status:200, ok:true, rows:1, captions:[claude, other], hidden:false, orbit:true});
    assert.equal((await call("showcases/me", 1, { rows: 1, captions: [claude, claude.replace("#0000", "#0001")] }, "seals")).status, 400);
    assert.equal((await call("showcases", 0, null, "seals")).showcases[0].captions[0], claude);
});

test("avatar orbit captions are independent, ordered, and preserve legacy writes", async () => {
    const { call, sqlite } = await setup();
    const prefix = "materialless Supporter #0001 · 2026-12-29 · ";
    const selected = [prefix+"GuitarMio", prefix+"Orbit"];
    const orbit = [prefix+"GuitarYui", prefix+"Pioneer", prefix+"GuitarMio", prefix+"Orbit", prefix+"ClaudeOrange"];
    const body = { rows: 1, captions: selected, orbit: true, hidden: true, orbit_captions: orbit };
    assert.equal((await call("showcases/me?orbit_limit=8", 0, body, "seals")).status, 401);
    for (const invalid of [null, {}, [...orbit, orbit[0]], [...orbit, "forged"], [...orbit, prefix+"GuitarAzusa", prefix+"SupporterDiamond", prefix+"SupporterGold", prefix+"SupporterSilver"]]) {
        assert.equal((await call("showcases/me?orbit_limit=8", 1, { ...body, orbit_captions: invalid }, "seals")).status, 400);
    }
    assert.equal((await call("showcases/me?orbit_limit=8", 1, { ...body, owner: 2 }, "seals")).status, 400);
    assert.deepEqual(await call("showcases/me?orbit_limit=8", 1, body, "seals"), {status:200, ok:true, ...body});
    assert.deepEqual((await call("showcases?orbit_limit=8", 0, null, "seals")).showcases,
        [{telegram_user_id: 1, ...body}]);
    // A legacy client's save does not erase the independent choice or change its response shape.
    const legacy = { rows: 2, captions: [selected[1]], hidden: false, orbit: false };
    assert.deepEqual(await call("showcases/me", 1, legacy, "seals"), {status:200, ok:true, ...legacy});
    assert.deepEqual((await call("showcases", 0, null, "seals")).showcases, [{telegram_user_id:1,...legacy}]);
    assert.deepEqual((await call("showcases?orbit_limit=8", 0, null, "seals")).showcases,
        [{telegram_user_id:1,...legacy,orbit_captions:orbit}]);
    assert.deepEqual(await call("showcases/me?orbit_limit=8", 1, { ...legacy, orbit: true }, "seals"),
        {status:200,ok:true,...legacy,orbit:true,orbit_captions:orbit});
    // Empty is explicit and must never fall back to the showcase.
    assert.deepEqual(await call("showcases/me?orbit_limit=8", 1, { ...legacy, orbit:true, orbit_captions:[] }, "seals"),
        {status:200,ok:true,...legacy,orbit:true,orbit_captions:[]});
    assert.equal((await call("showcases/me", 2, legacy, "seals")).ok, true);
    assert.equal((await call("showcases?orbit_limit=8&after=1", 0, null, "seals")).showcases[0].orbit_captions, undefined);
    // A corrupt independent selection remains empty, not legacy fallback.
    sqlite.prepare("UPDATE ml_seal_orbit_choices SET captions = ? WHERE telegram_user_id = ?").run("{", 1);
    assert.deepEqual((await call("showcases?orbit_limit=8", 0, null, "seals")).showcases[0].orbit_captions, []);
});

test("orbit-enabled public pages fit the Android 64KiB response limit", async () => {
    const { call, sqlite } = await setup();
    const prefix = "materialless Supporter #999999999 · 9999-12-31 · ";
    const eight = ["Orbit", "Pioneer", "GuitarMio", "GuitarYui", "GuitarAzusa", "SupporterDiamond", "SupporterGold", "SupporterSilver"].map(kind => prefix + kind);
    const insert = sqlite.prepare("INSERT INTO ml_seal_showcases (telegram_user_id, rows, captions) VALUES (?, ?, ?)");
    const orbit = sqlite.prepare("INSERT INTO ml_seal_orbit_choices (telegram_user_id, captions) VALUES (?, ?)");
    for (let i = 1; i <= 61; i++) {
        insert.run(4500000000000000 + i, 2, JSON.stringify(eight));
        orbit.run(4500000000000000 + i, JSON.stringify(eight));
    }
    const page = await call("showcases?after=0&orbit_limit=8", 0, null, "seals");
    assert.equal(page.showcases.length, 30);
    assert.ok(Buffer.byteLength(JSON.stringify({ showcases:page.showcases,after:page.after }),"utf8") < 65536);
    assert.equal(page.after, 4500000000000030);
    const next = await call("showcases?after=" + page.after + "&orbit_limit=8", 0, null, "seals");
    assert.equal(next.showcases.length, 30);
    const last = await call("showcases?after=" + next.after + "&orbit_limit=8", 0, null, "seals");
    assert.deepEqual(last.showcases, [{telegram_user_id:4500000000000061, rows:2, captions:eight, hidden:false,orbit:false,orbit_captions:eight}]);
    assert.equal(last.after, null);
});


test("link requests reject oversized and malformed input before database access; tokens are never cacheable", async () => {
    const { sqlite, DB } = await setup();
    const env = { DB };
    function link(path, body) {
        return worker.fetch(new Request("https://worker.test/v1/link/" + path, { method: "POST", body }), env);
    }
    for (const [path, body] of [["start", "{"], ["finish", "{}"], ["start", JSON.stringify({telegram_user_id: 1, junk: "x".repeat(5000)})],
        ["finish", JSON.stringify({secret: "x".repeat(5000)})]]) {
        assert.equal((await link(path, body)).status, 400);
    }
    sqlite.exec("CREATE TABLE link_requests(code TEXT, secret_hash TEXT, telegram_user_id INTEGER, expires_at INTEGER, confirmed INTEGER DEFAULT 0)");
    sqlite.exec("ALTER TABLE sessions ADD COLUMN created_at INTEGER");
    const start = await link("start", JSON.stringify({telegram_user_id: 1}));
    assert.equal(start.status, 200);
    assert.equal(start.headers.get("Cache-Control"), "no-store");
    const request = await start.json();
    assert.equal((await link("finish", JSON.stringify({secret: request.secret}))).status, 409);
    sqlite.prepare("UPDATE link_requests SET confirmed=1 WHERE code=?").run(request.code);
    const finish = await link("finish", JSON.stringify({secret: request.secret}));
    assert.equal(finish.status, 200);
    assert.equal(finish.headers.get("Cache-Control"), "no-store");
    const { token } = await finish.json();
    assert.equal((await link("finish", JSON.stringify({secret: request.secret}))).status, 409);
    const caps = authorization => worker.fetch(new Request("https://worker.test/v1/me/capabilities", {headers:{Authorization:authorization}}), env);
    assert.equal((await caps(token)).status, 401);
    assert.equal((await caps("Bearer " + token)).status, 200);
    assert.equal((await caps("Bearer " + "x".repeat(1024))).status, 401);
});
