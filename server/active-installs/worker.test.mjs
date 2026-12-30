import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { createHash } from "node:crypto";
import { handle, cleanup } from "./worker.mjs";

const day = 86_400_000;
const t = Date.UTC(2026, 11, 29, 12);
const a = "a".repeat(64), b = "b".repeat(64), c = "c".repeat(64);
const token = "test-admin-only-".repeat(4);
const hash = id => createHash("sha256").update(id).digest("hex");
const schema = readFileSync(new URL("./migrations/0001_activity.sql", import.meta.url), "utf8");

function setup() {
    const sqlite = new DatabaseSync(":memory:");
    sqlite.exec(schema);
    let calls = 0;
    class Statement {
        constructor(sql, args = []) { this.sql = sql; this.args = args; }
        bind(...args) { return new Statement(this.sql, args); }
        run() {
            calls++;
            const stmt = sqlite.prepare(this.sql);
            const params = Object.fromEntries(this.args.map((v, i) => ["?" + (i + 1), v]));
            if (this.sql.trimStart().startsWith("SELECT")) {
                return { success: true, results: stmt.all(params) };
            }
            stmt.run(params);
            return { success: true, results: [] };
        }
        async first() { return this.run().results[0]; }
        async all() { return this.run(); }
    }
    const DB = {
        prepare(sql) { return new Statement(sql); },
        async batch(stmts) {
            sqlite.exec("BEGIN IMMEDIATE");
            try {
                const results = stmts.map(stmt => stmt.run());
                sqlite.exec("COMMIT");
                return results;
            } catch (e) {
                sqlite.exec("ROLLBACK");
                throw e;
            }
        },
    };
    return { sqlite, env: { DB, ADMIN_TOKEN: token }, calls: () => calls };
}
function request(path, data, options = {}) {
    return new Request("https://worker.example" + path, {
        method: data === undefined ? "GET" : "POST",
        headers: data === undefined ? undefined : { "content-type": "application/json" },
        body: data === undefined ? undefined : JSON.stringify(data),
        ...options,
    });
}
async function call(env, path, data, now = t, options) {
    return handle(request(path, data, options), env, {}, now);
}
async function post(env, path, data, now = t, status = 200) {
    const response = await call(env, path, data, now);
    assert.equal(response.status, status);
    if (status === 200) assert.deepEqual(await response.json(), { ok: true });
    return response;
}
const heartbeat = (env, id, now = t, version = "1.9.4-beta.7") =>
    post(env, "/v1/heartbeat", {id, version}, now);
const forget = (env,id,now = t) => post(env, "/v1/forget", {id}, now);
const fetchCounts = async (env, now = t) => (await call(env, "/v1/counts", undefined, now)).json();
const getAdmin = (env, now = t, auth = token) =>
    call(env, "/v1/admin", undefined, now, { headers: { authorization: "Bearer " + auth } });

test("deduplicates across heartbeats, windows, day and version", async () => {
    const { env, sqlite } = setup();
    await heartbeat(env, c, t - 20 * day);
    await heartbeat(env, b, t - 2 * day);
    await heartbeat(env, a, t - day);
    await heartbeat(env, a, t);
    await heartbeat(env, a, t + 1000, "1.9.4-beta.8");
    await heartbeat(env, a, t + 2000, "1.9.4-beta.8");
    assert.deepEqual(await fetchCounts(env, t + 2000), { active24h: 1, active7d: 2, active30d: 3, asOf: t + 2000 });
    const data = await (await getAdmin(env, t + 2000)).json();
    assert.equal(data.daily.filter(row => row.day === Math.floor(t/day)).length, 1);
    assert.equal(data.daily.find(row => row.day === Math.floor(t/day)).version, "1.9.4-beta.8");
    assert.equal(data.versions.reduce((sum,row) => sum + row.count, 0), 3);
    const rows = sqlite.prepare("SELECT * FROM installs").all();
    assert.equal(rows.length, 3);
    assert.equal(rows.find(row => row.id_hash === hash(a)).last_seen, t + 1000);
    assert.equal(rows.some(row => row.id_hash === a), false);
    assert.ok(!JSON.stringify(data).includes(hash(a)));
    assert.ok(!JSON.stringify(data).includes(token));
    sqlite.close();
});

test("atomic forget removes all recent and historical rows, blocks late heartbeat", async () => {
    const { env, sqlite } = setup();
    await heartbeat(env, a, t - day);
    await heartbeat(env, b);
    await heartbeat(env, a);
    await forget(env, a);
    await forget(env, a);
    await post(env, "/v1/heartbeat", {id: a, version:"1.9.4"}, t + 1, 410);
    assert.equal(sqlite.prepare("SELECT COUNT(*) AS n FROM activity_days WHERE id_hash=?").get(hash(a)).n, 0);
    assert.equal(sqlite.prepare("SELECT COUNT(*) AS n FROM installs").get().n, 1);
    assert.equal(sqlite.prepare("SELECT expires_at FROM revoked WHERE id_hash=?").get(hash(a)).expires_at, t + 35 * day);
    assert.equal((await fetchCounts(env)).active24h, 1);
    sqlite.close();
});

test("forget before first or concurrent heartbeat never restores an installation", async () => {
    const { env, sqlite } = setup();
    await forget(env, a);
    await post(env, "/v1/heartbeat", {id:a,version:"1.9.4"}, t, 410);
    const [h, f] = await Promise.all([
        call(env,"/v1/heartbeat",{id:b, version:"1.9.4"}),
        call(env,"/v1/forget",{id:b})
    ]);
    assert.ok([200,410].includes(h.status));
    assert.equal(f.status,200);
    assert.equal(sqlite.prepare("SELECT COUNT(*) AS n FROM installs").get().n,0);
    assert.equal(sqlite.prepare("SELECT COUNT(*) AS n FROM activity_days").get().n,0);
    sqlite.close();
});

test("rolling boundaries and expiry are derived from server time", async () => {
    const { env, sqlite } = setup();
    await heartbeat(env,a,t-day);
    await heartbeat(env,b,t-7*day);
    await heartbeat(env,c,t-30*day);
    assert.deepEqual(await fetchCounts(env),{active24h:1,active7d:2,active30d:3,asOf:t});
    assert.deepEqual(await fetchCounts(env,t+1),{active24h:0,active7d:1,active30d:2,asOf:t+1});
    await forget(env,b,t);
    await cleanup(env,t+36*day);
    for(const table of ["installs","activity_days","revoked"])
        assert.equal(sqlite.prepare("SELECT COUNT(*) AS n FROM "+table).get().n,0);
    await heartbeat(env,b,t+36*day);
    assert.equal((await fetchCounts(env,t+36*day)).active24h,1);
    sqlite.close();
});

test("rejects malformed, oversize, non-JSON, extra fields, queries, HTTP and methods", async () => {
    const {env,sqlite,calls}=setup();
    for(const data of [
        {},null,[],{id:a},{id:"A".repeat(64),version:"1.9.4"},{id:a,version:"x<script>"},
        {id:a,version:"1.9.4-"+"x".repeat(70)},{id:a,version:"1.9.4",phone:"123"},
        {id:a,version:"1.9.4",extra:"x".repeat(1024)}
    ]) assert.equal((await call(env,"/v1/heartbeat",data)).status,400);
    assert.equal((await call(env,"/v1/heartbeat",{id:a,version:"1.9.4"},t,{headers:{"content-type":"text/plain"}})).status,400);
    assert.equal((await call(env,"/v1/heartbeat",{id:a,version:"1.9.4"},t,{body:"{"})).status,400);
    assert.equal((await call(env,"/v1/forget",{id:a,version:"1.9.4"})).status,400);
    assert.equal((await call(env,"/v1/counts?x=y")).status,400);
    assert.equal((await handle(new Request("http://worker.example/v1/counts"),env,{},t)).status,400);
    assert.equal((await call(env,"/v1/heartbeat")).status,405);
    assert.equal((await call(env,"/not_found")).status,404);
    assert.equal(calls(),0);
    sqlite.close();
});

test("admin fail-closed auth and public aggregate-only responses",async()=>{
    const {env,sqlite}=setup();
    await heartbeat(env,a);
    assert.equal((await call(env,"/v1/admin")).status,401);
    assert.equal((await getAdmin(env,t,"incorrect")).status,401);
    assert.equal((await getAdmin({...env,ADMIN_TOKEN:"short"},t,"short")).status,401);
    const response=await getAdmin(env);
    assert.equal(response.status,200);
    assert.equal(response.headers.get("cache-control"),"no-store");
    assert.equal(response.headers.get("access-control-allow-origin"),null);
    const p=await call(env,"/admin");
    assert.equal(p.status,200);
    assert.ok(p.headers.get("content-security-policy").includes("frame-ancestors 'none'"));
    assert.equal(Object.keys(await fetchCounts(env)).sort().join(","),"active24h,active30d,active7d,asOf");
    sqlite.close();
});

test("public counts use shared 5-minute cache; admin bypasses it",async()=>{
    const {env,sqlite,calls}=setup();
    const cache=new Map();
    const pending=[];
    const context={waitUntil(p){pending.push(p);}};
    globalThis.caches={default:{
        async match(req){return cache.get(req.url)?.clone();},
        async put(req,res){cache.set(req.url,res.clone());},
    }};
    try{
        await heartbeat(env,a);
        let response=await handle(request("/v1/counts"),env,context,t);
        assert.equal(response.headers.get("cache-control"),"public, max-age=300");
        assert.equal((await response.json()).active24h,1);
        await Promise.all(pending);
        await forget(env,a);
        const before=calls();
        response=await handle(request("/v1/counts"),env,context,t+1000);
        assert.equal((await response.json()).active24h,1);
        assert.equal(calls(),before);
        assert.equal((await (await getAdmin(env,t+1000)).json()).active24h,0);
    }finally{
        delete globalThis.caches;
        sqlite.close();
    }
});

test("service errors never reveal database details or request content",async()=>{
    const {env,sqlite}=setup();
    env.DB.batch=async()=>{throw Error("private "+a);};
    const res=await call(env,"/v1/heartbeat",{id:a,version:"1.9.4"});
    assert.equal(res.status,503);
    assert.deepEqual(await res.json(),{error:"unavailable"});
    sqlite.close();
});
