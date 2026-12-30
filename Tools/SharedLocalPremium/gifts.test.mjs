import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";

const source = readFileSync(new URL("./worker.js", import.meta.url), "utf8");
const { default: worker } = await import("data:text/javascript;base64," + Buffer.from(source).toString("base64"));
const schema = readFileSync(new URL("./gifts.sql", import.meta.url), "utf8");
const adminSchema = readFileSync(new URL("./gifts-admin.sql", import.meta.url), "utf8");
const chatSchema = readFileSync(new URL("./gifts-chat.sql", import.meta.url), "utf8");
const freshId = () => crypto.randomUUID();

function database() {
    const sqlite = new DatabaseSync(":memory:");
    sqlite.exec("CREATE TABLE sessions (token_hash TEXT, telegram_user_id INTEGER)");
    sqlite.exec(schema);
    sqlite.exec(schema);
    const sealSchema = readFileSync(new URL("./seal-preferences.sql", import.meta.url), "utf8");
    sqlite.exec(sealSchema);
    sqlite.exec(sealSchema);
    const showcaseSchema = readFileSync(new URL("./seal-showcases.sql", import.meta.url), "utf8");
    sqlite.exec(showcaseSchema);
    sqlite.exec(showcaseSchema);
    sqlite.exec(chatSchema);
    sqlite.exec(chatSchema);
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
    async function call(path, id = 0, body, service = "gifts") {
        const response = await worker.fetch(new Request("https://worker.test/v1/" + service + "/" + path, {
            method: body ? "POST" : "GET",
            headers: id ? { Authorization: "Bearer " + tokens[id] } : {},
            body: body && JSON.stringify(body),
        }), { DB });
        return { status: response.status, ...(await response.json()) };
    }
    async function operate(id, kind, fields = {}, operation_id = freshId()) {
        return call("operate", id, { kind, operation_id, ...fields });
    }
    return { sqlite, DB, call, operate };
}

test("unlimited gifts, verified owners, replay-safe transfers and badge removal", async () => {
    const { call, operate } = await setup();
    assert.equal((await operate(0, "mint", { model: "comet" })).status, 401);
    assert.equal((await operate(1, "credit", { target: 1, credit: 5000 })).status, 400);
    const mintId = freshId();
    for (let i = 0; i < 2; i++) {
        assert.equal((await operate(1, "mint", { model: "comet", title: "Test", source_slug: "Gift-5" }, mintId)).ok, true);
    }
    assert.equal((await operate(1, "mint", { model: "comet" })).ok, true);
    const owner = await call("users/1");
    assert.equal(owner.gifts.length, 2);
    const gift = owner.gifts.find(g => g.title === "Test").id;
    assert.equal((await operate(2, "send", { gift, target: 1 })).error, "not_owner");
    assert.equal((await operate(1, "wear", { gift })).ok, true);
    assert.equal((await call("users/1?badge=1")).badge.id, gift);
    const move = freshId();
    assert.equal((await operate(1, "send", { gift, target: 2 }, move)).ok, true);
    assert.equal((await operate(1, "send", { gift, target: 2 }, move)).ok, true);
    assert.equal((await call("users/1?badge=1")).badge, null);
    assert.equal((await call("users/2")).gifts[0].owner_id, 2);
    assert.equal((await operate(2, "wear", { gift })).ok, true);
    assert.equal((await operate(2, "remove")).ok, true);
    assert.equal((await call("users/2?badge=1")).badge, null);
});

test("limited edition, points and history update together with one welcome grant", async () => {
    const { sqlite, call, operate } = await setup();
    sqlite.prepare("UPDATE ml_gift_models SET edition_size = 1 WHERE id = 'aurora'").run();
    const purchase = freshId();
    assert.equal((await operate(1, "buy", { model: "aurora" }, purchase)).ok, true);
    assert.equal((await operate(1, "buy", { model: "aurora" }, purchase)).ok, true);
    assert.equal((await operate(2, "buy", { model: "aurora" })).error, "sold_out");
    assert.equal((await operate(2, "buy", { model: "prism" })).error, "insufficient_points");
    const balance = await call("me", 1);
    assert.equal(balance.balance, 40);
    assert.deepEqual(balance.history.map(row => row.delta), [-60, 100]);
    assert.equal((await call("me", 2)).balance, 100);
    const sold = (await call("users/1")).gifts[0];
    assert.equal(sold.edition_number, 1);
    assert.equal(sold.edition_size, 1);
    assert.equal((await call("users/2")).gifts.length, 0);
});

test("public collections can be paged without repeating gifts", async () => {
    const { call, operate } = await setup();
    for (let i = 0; i < 33; i++) assert.equal((await operate(1, "mint", { model: "moon" })).ok, true);
    const first = await call("users/1");
    const rest = await call("users/1?before=" + first.before);
    assert.equal(first.gifts.length, 30);
    assert.equal(rest.gifts.length, 3);
    assert.equal(new Set([...first.gifts, ...rest.gifts].map(g => g.id)).size, 33);
    assert.equal(rest.before, null);
});

test("decorations are delivered free, atomically, and appear in both private chat histories", async () => {
    const { sqlite, call, operate } = await setup();
    sqlite.prepare("UPDATE ml_gift_models SET edition_size = 1 WHERE id = 'aurora'").run();
    await call("me", 1);
    const request = { operation_id: freshId(), target: 2, model: "aurora" };
    assert.equal((await call("give", 0, request)).status, 401);
    assert.equal((await call("give", 1, { ...request, target: 1 })).error, "bad_recipient");
    for (let attempt = 0; attempt < 2; attempt++) {
        assert.equal((await call("give", 1, request)).ok, true);
    }
    assert.equal((await call("give", 1, { ...request, operation_id: freshId() })).error, "sold_out");
    assert.equal((await call("me", 1)).balance, 100);
    assert.equal((await call("users/1")).gifts.length, 0);
    const collection = (await call("users/2")).gifts;
    assert.equal(collection.length, 1);
    assert.equal(collection[0].owner_id, 2);
    assert.equal(collection[0].edition_number, 1);
    assert.equal((await call("chat/2", 0)).status, 401);
    assert.deepEqual((await call("chat/2", 3)).gifts, []);
    assert.deepEqual((await call("chat/2", 1)).gifts, (await call("chat/1", 2)).gifts);
    assert.equal((await call("chat/1", 2)).gifts[0].sender_id, 1);
    assert.equal((await call("chat/1", 2)).gifts.length, 1);

    const base = { operation_id: freshId(), target: 2, telegram_gift_id: "9223372036854775807", title: "Gift" };
    assert.equal((await call("give", 1, { ...base, telegram_gift_id: "9223372036854775808" })).error, "bad_decoration");
    assert.equal((await call("give", 1, base)).ok, true);
    const gift = (await call("chat/1", 2)).gifts[0];
    assert.equal(gift.telegram_gift_id, base.telegram_gift_id);
    assert.equal(gift.source_slug, null);
    assert.equal((await operate(2, "send", { gift: gift.id, target: 3 })).ok, true);
    assert.equal((await call("chat/2", 3)).gifts[0].id, gift.id);
    assert.equal((await call("chat/1", 2)).gifts[0].sender_id, 1);
    assert.equal((await call("users/3")).gifts[0].owner_id, 3);
});

test("private bot admin authorizes each operation and shares balances and editions with the store", async t => {
    const { sqlite, DB, call, operate } = await setup();
    sqlite.exec(adminSchema);
    sqlite.exec(adminSchema);
    const admin = 5712345678;
    const env = { DB, TELEGRAM_WEBHOOK_SECRET: "test-secret", GIFT_ADMIN_TELEGRAM_ID: String(admin) };
    const replies = [];
    t.mock.method(globalThis, "fetch", async (url, options) => {
        assert.ok(url.endsWith("/sendMessage"));
        replies.push(JSON.parse(options.body));
        return Response.json({ ok: true });
    });

    let messageId = 0;
    async function send(text, {
        user = admin, chat = user, type = "private", secret = env.TELEGRAM_WEBHOOK_SECRET, id = ++messageId,
    } = {}) {
        return worker.fetch(new Request("https://worker.test/telegram/webhook", {
            method: "POST",
            headers: { "X-Telegram-Bot-Api-Secret-Token": secret },
            body: JSON.stringify({ message: { text, message_id: id, from: { id: user }, chat: { id: chat, type } } }),
        }), env);
    }

    async function draft(action, details) {
        assert.equal((await send(action)).status, 200);
        assert.deepEqual(replies.at(-1).reply_markup.keyboard, [["Отмена"]]);
        assert.equal((await send(details)).status, 200);
        const reply = replies.at(-1);
        assert.equal(reply.chat_id, admin);
        const confirmation = reply.reply_markup.keyboard[0][0];
        assert.match(confirmation, /^Подтвердить /);
        return confirmation;
    }

    assert.equal((await send("/admin", { secret: "wrong" })).status, 403);
    await send("/admin", { user: 2 });
    await send("/admin", { type: "group" });
    await send("/admin", { chat: 2 });
    delete env.GIFT_ADMIN_TELEGRAM_ID;
    await send("/admin");
    assert.equal(replies.length, 0);
    env.GIFT_ADMIN_TELEGRAM_ID = String(admin);
    await send("/admin");
    assert.match(replies.at(-1).text, /Управление подарками/);
    assert.deepEqual(replies.at(-1).reply_markup.keyboard, [["Начислить баллы", "Выдать лимитку"], ["Создать серию"]]);
    const menuReplies = replies.length;
    await send("/transfergift https://t.me/nft/Snow-12 222");
    await send("Передать Telegram " + freshId());
    assert.equal(replies.length, menuReplies);
    const businessUpdate = await worker.fetch(new Request("https://worker.test/telegram/webhook", {
        method: "POST",
        headers: { "X-Telegram-Bot-Api-Secret-Token": env.TELEGRAM_WEBHOOK_SECRET },
        body: JSON.stringify({ business_connection: { id: "stock", is_enabled: true, user: { id: admin } } }),
    }), env);
    assert.equal(businessUpdate.status, 200);
    assert.equal(replies.length, menuReplies);
    await send("Начислить баллы", { user: 2 });
    assert.equal(sqlite.prepare("SELECT count(*) AS total FROM ml_gift_admin_drafts").get().total, 0);
    sqlite.exec("CREATE TABLE link_requests (code TEXT, telegram_user_id INTEGER, expires_at INTEGER, confirmed INTEGER)");
    sqlite.exec("INSERT INTO link_requests VALUES ('test-link', 2, unixepoch() + 300, 0)");
    await send("/start test-link", { user: 2 });
    assert.equal(sqlite.prepare("SELECT confirmed FROM link_requests").get().confirmed, 1);
    assert.equal(replies.at(-1).chat_id, 2);

    const credit = await draft("Начислить баллы", "2 250");
    await send(credit, { user: 2 });
    assert.equal((await call("me", 2)).balance, 100);
    await Promise.all([send(credit), send(credit)]);
    assert.equal((await call("me", 2)).balance, 350);
    assert.deepEqual((await call("me", 2)).history.map(row => row.delta), [250, 100]);

    const cancelled = await draft("Начислить баллы", "2 300");
    await send("Отмена");
    const next = await draft("Начислить баллы", "2 400");
    await send(cancelled);
    assert.equal((await call("me", 2)).balance, 350);
    sqlite.exec("UPDATE ml_gift_admin_drafts SET expires_at = unixepoch() - 1");
    await send(next);
    assert.equal((await call("me", 2)).balance, 350);

    const create = await draft("Создать серию", "snow | Снежная ночь | https://t.me/nft/Snow-12 | 50 | 2");
    await send(create);
    await send(create);
    const model = (await call("catalog")).models.find(row => row.id === "snow");
    assert.equal(model.edition_size, 2);
    assert.equal(model.price, 50);
    assert.equal(model.source_slug, "Snow-12");
    assert.equal(model.icon, "🎁");
    await send(await draft("Создать серию", "snow | Другая | Moon-31 | 75 | 3"));
    assert.match(replies.at(-1).text, /код уже занят/);

    const issue = await draft("Выдать лимитку", "snow 2");
    await send(issue, { user: 2 });
    assert.equal((await call("users/2")).gifts.length, 0);
    await send(issue);
    await send(issue);
    const received = (await call("users/2")).gifts;
    assert.equal(received.length, 1);
    assert.equal(received[0].edition_number, 1);
    assert.equal(received[0].owner_id, 2);
    assert.equal(received[0].maker_id, admin);
    assert.equal(received[0].source_slug, "Snow-12");
    assert.equal((await call("me", 2)).balance, 350);
    assert.equal((await operate(1, "buy", { model: "snow" })).ok, true);
    assert.equal((await call("users/1")).gifts[0].edition_number, 2);
    await send(await draft("Выдать лимитку", "snow 2"));
    assert.match(replies.at(-1).text, /Тираж закончился/);
    assert.equal((await call("users/2")).gifts.length, 1);
    assert.equal((await operate(2, "wear", { gift: received[0].id })).ok, true);
    assert.equal((await operate(2, "send", { gift: received[0].id, target: 1 })).ok, true);
    assert.equal((await call("users/1")).gifts.length, 2);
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
