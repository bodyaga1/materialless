import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
const source = readFileSync(new URL("./worker.js", import.meta.url), "utf8");
const { default: worker } = await import("data:text/javascript;base64," + Buffer.from(source).toString("base64"));
const sql = name => readFileSync(new URL("./" + name, import.meta.url), "utf8");
const sample = { design_style: (255 << 14) | (3 << 5), design_shape: 53, design_frame: 5 << 25,
  design_crop: 40401 * 80 + 40200, design_palette: 1, design_hide_star: 1 };
async function setup() {
  const db = new DatabaseSync(":memory:");
  db.exec(`PRAGMA foreign_keys = ON;
    CREATE TABLE sessions (token_hash TEXT, telegram_user_id INTEGER);
    CREATE TABLE profiles (telegram_user_id INTEGER PRIMARY KEY, profile_color_id INTEGER, profile_emoji_id TEXT, show_premium_icon INTEGER, updated_at INTEGER);`);
  db.exec(sql("emoji-status.sql"));
  db.exec(sql("profile-design.sql"));
  db.exec(sql("profile-design.sql"));
  for (const id of [11, 22]) {
    const token = Buffer.from(await crypto.subtle.digest("SHA-256", new TextEncoder().encode("test-token-" + id))).toString("hex");
    db.prepare("INSERT INTO sessions VALUES (?, ?)").run(token, id);
  }
  const DB = { prepare(query) { return { bind(...args) { return {
    async run() { return { meta: db.prepare(query).run(...args) }; },
    async first() { return db.prepare(query).get(...args); }
  }; } }; } };
  async function call(path, method = "GET", id = null, body) {
    const response = await worker.fetch(new Request("https://worker.test" + path, { method,
      headers: id ? { Authorization: "Bearer test-token-" + id } : {},
      body: body === undefined ? undefined : JSON.stringify(body) }), { DB });
    return { status: response.status, data: await response.json() };
  }
  return { db, call };
}
const route = "/v1/me/profile-design";
function designFields(data) { return Object.fromEntries(Object.keys(sample).map(key => [key, data[key]])); }
test("owner auth, independent from Local Premium, all eight cover flags, exact public fields and removal", async () => {
  const { db, call } = await setup();
  assert.equal((await call(route, "PUT", null, sample)).status, 401);
  assert.equal((await call("/v1/profiles/11")).status, 404);
  assert.equal((await call(route, "PUT", 11, { ...sample, telegram_user_id: 22 })).status, 400);
  assert.equal((await call(route, "PUT", 11, sample)).data.profile_design_version, 1);
  assert.equal(db.prepare("SELECT COUNT(*) AS n FROM profiles").get().n, 0, "no Local Premium grant");
  const row = (await call("/v1/profiles/11")).data;
  assert.deepEqual(designFields(row), sample);
  assert.equal(row.show_premium_icon, null);
  assert.equal((await call("/v1/profiles/22")).status, 404);
  assert.equal((await call(route, "PUT", 22, { ...sample, design_hide_star: 0 })).status, 200);
  assert.equal((await call(route, "DELETE", 22)).status, 200);
  assert.equal((await call("/v1/profiles/22")).status, 404);
  assert.deepEqual(designFields((await call("/v1/profiles/11")).data), sample);
  assert.equal((await call(route, "DELETE", null)).status, 401);
  assert.equal((await call(route, "DELETE", 11)).status, 200);
  assert.equal((await call(route, "DELETE", 11)).status, 200, "idempotent opt-out");
  assert.equal((await call("/v1/profiles/11")).status, 404);
});
test("public design and old appearance record remain independent", async () => {
  const { db, call } = await setup();
  db.prepare("INSERT INTO profiles VALUES (11, 3, '9223372036854775807', 1, 0)").run();
  db.prepare("INSERT INTO profile_emoji_statuses VALUES (11, '9007199254740993', NULL)").run();
  assert.equal((await call(route, "PUT", 11, sample)).status, 200);
  let row = (await call("/v1/profiles/11")).data;
  assert.equal(row.profile_emoji_id, "9223372036854775807");
  assert.equal(row.emoji_status_id, "9007199254740993");
  assert.equal(row.show_premium_icon, 1);
  assert.equal((await call("/v1/me/appearance", "PUT", 11, { profile_color_id: 4, show_premium_icon: false })).status, 200);
  row = (await call("/v1/profiles/11")).data;
  assert.deepEqual(designFields(row), sample);
  assert.equal(row.show_premium_icon, 0);
  assert.equal((await call("/v1/me/appearance", "DELETE", 11)).status, 200);
  assert.deepEqual(designFields((await call("/v1/profiles/11")).data), sample);
  assert.equal((await call(route, "DELETE", 11)).status, 200);
  assert.equal((await call("/v1/profiles/11")).status, 404);
  // Old appearance-only user remains reachable; new design fields absent.
  db.prepare("INSERT INTO profiles VALUES (22, 3, NULL, 1, 0)").run();
  row = (await call("/v1/profiles/22")).data;
  assert.equal(row.show_premium_icon, 1);
  assert.ok(Object.values(designFields(row)).every(v => v === null));
});
test("malformed styles, payloads and private fields rejected without modifying row", async () => {
  const { call } = await setup();
  assert.equal((await call(route, "PUT", 11, sample)).status, 200);
  const bad = [null, [], {}, { ...sample, selfie: "private" }, { ...sample, design_style: 1 << 22 },
    { ...sample, design_style: 512 }, { ...sample, design_style: (1 << 14) }, { ...sample, design_style: 255 << 14 | 1024 },
    { ...sample, design_style: (2 << 11) }, { ...sample, design_style: 7 << 2 }, { ...sample, design_shape: 4 },
    { ...sample, design_shape: 54 }, { ...sample, design_frame: 0 }, { ...sample, design_frame: (5 << 25) | 2 },
    { ...sample, design_crop: 0 }, { ...sample, design_crop: 8120601 }, { ...sample, design_palette: "1" },
    { ...sample, design_hide_star: true }, { ...sample, design_hide_star: 2 }, { ...sample, design_palette: 1.5 }];
  for (const body of bad) assert.equal((await call(route, "PUT", 11, body)).status, 400, JSON.stringify(body));
  assert.deepEqual(designFields((await call("/v1/profiles/11")).data), sample);
});
