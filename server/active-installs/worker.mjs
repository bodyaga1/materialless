const DAY = 86_400_000;
const RETENTION = 35 * DAY;
const HEARTBEAT_INTERVAL = 3_600_000;
const MAX_BODY = 512;
const ID = /^[0-9a-f]{64}$/;
const VERSION = /^[0-9]{1,6}\.[0-9]{1,6}\.[0-9]{1,6}(?:[-+][A-Za-z0-9.-]+)*$/;
const encoder = new TextEncoder();
const jsonHeaders = {
    "content-type": "application/json; charset=utf-8",
    "cache-control": "no-store",
    "x-content-type-options": "nosniff",
    "referrer-policy": "no-referrer",
};

function json(value, status = 200, headers = {}) {
    return new Response(JSON.stringify(value), { status, headers: { ...jsonHeaders, ...headers } });
}
const error = (code, status, headers) => json({ error: code }, status, headers);

async function readObject(request, keys) {
    if (!/^application\/json(?:\s*;\s*charset\s*=\s*utf-8)?$/i.test(request.headers.get("content-type") ?? "")) {
        return null;
    }
    const size = request.headers.get("content-length");
    if (size !== null && (!/^\d+$/.test(size) || Number(size) > MAX_BODY)) return null;
    const reader = request.body?.getReader();
    if (!reader) return null;
    let used = 0;
    const bytes = new Uint8Array(MAX_BODY);
    try {
        for (;;) {
            const { done, value } = await reader.read();
            if (done) break;
            if (used + value.length > MAX_BODY) {
                await reader.cancel();
                return null;
            }
            bytes.set(value, used);
            used += value.length;
        }
        const obj = JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(bytes.subarray(0, used)));
        if (!obj || Array.isArray(obj) || typeof obj !== "object"
                || Object.keys(obj).length !== keys.length
                || keys.some(k => !Object.hasOwn(obj, k) || typeof obj[k] !== "string")) {
            return null;
        }
        return ID.test(obj.id) ? obj : null;
    } catch {
        return null;
    } finally {
        reader.releaseLock();
    }
}

async function hash(value) {
    return new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(value)));
}

async function idHash(id) {
    return Array.from(await hash(id), n => n.toString(16).padStart(2, "0")).join("");
}

async function adminAuthorized(request, env) {
    if (typeof env.ADMIN_TOKEN !== "string" || env.ADMIN_TOKEN.length < 32) return false;
    const authorization = request.headers.get("authorization");
    if (!authorization || !authorization.startsWith("Bearer ") || authorization.length > 1024) return false;
    const [a, b] = await Promise.all([hash(authorization.slice(7)), hash(env.ADMIN_TOKEN)]);
    let diff = 0;
    for (let i = 0; i < a.length; i++) diff |= a[i] ^ b[i];
    return diff === 0;
}

async function heartbeat(request, env, now) {
    const body = await readObject(request, ["id", "version"]);
    if (!body || body.version.length > 64 || !VERSION.test(body.version)) return error("invalid_body", 400);
    const id = await idHash(body.id);
    // A batch is atomic in D1. A forget racing with this request either deletes
    // these rows afterward or its tombstone prevents both inserts.
    const active = env.DB.prepare(`
        INSERT INTO installs (id_hash, version, last_seen)
        SELECT ?1, ?2, ?3
        WHERE NOT EXISTS (SELECT 1 FROM revoked WHERE id_hash = ?1 AND expires_at > ?3)
        ON CONFLICT(id_hash) DO UPDATE SET version = excluded.version, last_seen = excluded.last_seen
        WHERE excluded.last_seen >= installs.last_seen
          AND (excluded.version <> installs.version OR excluded.last_seen >= installs.last_seen + ?4)
    `).bind(id, body.version, now, HEARTBEAT_INTERVAL);
    const daily = env.DB.prepare(`
        INSERT INTO activity_days (id_hash, utc_day, version, last_seen)
        SELECT ?1, ?2, ?3, ?4
        WHERE EXISTS (SELECT 1 FROM installs WHERE id_hash = ?1)
          AND NOT EXISTS (SELECT 1 FROM revoked WHERE id_hash = ?1 AND expires_at > ?4)
        ON CONFLICT(id_hash, utc_day) DO UPDATE SET version = excluded.version, last_seen = excluded.last_seen
        WHERE excluded.last_seen >= activity_days.last_seen
          AND (excluded.version <> activity_days.version OR excluded.last_seen >= activity_days.last_seen + ?5)
    `).bind(id, Math.floor(now / DAY), body.version, now, HEARTBEAT_INTERVAL);
    const revoked = env.DB.prepare("SELECT 1 AS revoked FROM revoked WHERE id_hash = ?1 AND expires_at > ?2").bind(id, now);
    const result = await env.DB.batch([active, daily, revoked]);
    if (result.some(r => !r.success)) return error("unavailable", 503);
    if (result[2].results.length) return error("revoked", 410);
    return json({ ok: true });
}

async function forget(request, env, now) {
    const body = await readObject(request, ["id"]);
    if (!body) return error("invalid_body", 400);
    const id = await idHash(body.id);
    const result = await env.DB.batch([
        env.DB.prepare(`
            INSERT INTO revoked (id_hash, expires_at) VALUES (?1, ?2)
            ON CONFLICT(id_hash) DO UPDATE SET expires_at = MAX(revoked.expires_at, excluded.expires_at)
        `).bind(id, now + RETENTION),
        env.DB.prepare("DELETE FROM activity_days WHERE id_hash = ?1").bind(id),
        env.DB.prepare("DELETE FROM installs WHERE id_hash = ?1").bind(id),
    ]);
    if (result.some(r => !r.success)) return error("unavailable", 503);
    return json({ ok: true });
}

async function aggregates(env, now) {
    const row = await env.DB.prepare(`
        SELECT
            COUNT(CASE WHEN last_seen >= ?1 THEN 1 END) AS active24h,
            COUNT(CASE WHEN last_seen >= ?2 THEN 1 END) AS active7d,
            COUNT(*) AS active30d
        FROM installs WHERE last_seen >= ?3
    `).bind(now - DAY, now - 7 * DAY, now - 30 * DAY).first();
    return { active24h: row.active24h, active7d: row.active7d, active30d: row.active30d, asOf: now };
}

async function counts(request, env, ctx, now) {
    // Per-location edge cache, no identifying keys, cookies or headers.
    const key = new Request(new URL("/v1/counts", request.url), { method: "GET" });
    const cache = globalThis.caches?.default;
    if (cache) {
        try {
            const hit = await cache.match(key);
            if (hit) return hit;
        } catch { /* a cache failure must not stop counting */ }
    }
    const response = json(await aggregates(env, now), 200, { "cache-control": "public, max-age=300" });
    if (cache && ctx?.waitUntil) ctx.waitUntil(cache.put(key, response.clone()).catch(() => {}));
    return response;
}

async function admin(request, env, now) {
    if (!await adminAuthorized(request, env)) {
        return error("unauthorized", 401, { "www-authenticate": 'Bearer realm="materialless activity"' });
    }
    const totals = await aggregates(env, now);
    const daily = await env.DB.prepare(`
        SELECT utc_day AS day, version, COUNT(*) AS count
        FROM activity_days WHERE utc_day >= ?1
        GROUP BY utc_day, version ORDER BY utc_day DESC, version
    `).bind(Math.floor(now / DAY) - 29).all();
    const versions = await env.DB.prepare(`
        SELECT version, COUNT(*) AS count FROM installs WHERE last_seen >= ?1
        GROUP BY version ORDER BY count DESC, version
    `).bind(now - 30 * DAY).all();
    if (!daily.success || !versions.success) return error("unavailable", 503);
    return json({ ...totals, daily: daily.results, versions: versions.results });
}

const ADMIN_PAGE = `<!doctype html>
<html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>materialless · Активные установки</title>
<style>
:root{color-scheme:dark;font:16px system-ui;background:#101114;color:#eee}body{max-width:900px;margin:32px auto;padding:0 16px}
h1{font-size:1.55rem}section{border-radius:24px;padding:20px;margin:16px 0;background:#25262d}
input,button{font:inherit;border:0;border-radius:20px;padding:12px 16px}input{background:#393b46;width:min(100%,35ch);box-sizing:border-box}
button{background:#b4bded;color:#19213a;font-weight:600;cursor:pointer;margin:8px}#numbers{display:grid;grid-template-columns:repeat(auto-fit,minmax(120px,1fr));gap:12px}
strong{font-size:2rem;display:block}.row{display:grid;grid-template-columns:8rem 1fr 4rem;gap:12px;align-items:center;margin:10px 0}
.bar{background:#afb8e5;border-radius:9px;height:12px;min-width:2px}.muted{color:#aaa}table{width:100%;border-collapse:collapse;overflow-wrap:anywhere}td,th{text-align:left;padding:7px;border-bottom:1px solid #444}
</style>
<h1>materialless · Активные установки</h1>
<p class="muted">Учитываются только установки с согласием. Это не число людей.</p>
<section><label for="token">Ключ администратора</label><br><input id="token" type="password" autocomplete="off" spellcheck="false"><button id="load">Обновить</button><button id="logout">Очистить</button><p id="status" role="status"></p></section>
<div id="data" hidden><section><div id="numbers"></div><p id="asof" class="muted"></p></section>
<section><h2>За последние 30 дней (UTC)</h2><div id="chart"></div></section>
<section><h2>Версии активных за 30 дней</h2><table><thead><tr><th>Версия</th><th>Установки</th></tr></thead><tbody id="versions"></tbody></table></section>
<section><h2>По дням и версиям</h2><table><thead><tr><th>Дата, UTC</th><th>Версия</th><th>Установки</th></tr></thead><tbody id="daily"></tbody></table></section></div>
<script>
const $=id=>document.getElementById(id);
function el(tag,text){const n=document.createElement(tag);if(text!==undefined)n.textContent=String(text);return n;}
function rows(container,values){container.replaceChildren();for(const row of values){const tr=el("tr");for(const value of row)tr.append(el("td",value));container.append(tr);}}
function dayString(day){return new Date(day*86400000).toISOString().slice(0,10);}
let serial=0;
$("logout").onclick=()=>{serial++;$("token").value="";$("data").hidden=true;$("status").textContent="";};
$("load").onclick=async()=>{
    const current=++serial;
    $("status").textContent="Загрузка…";
    $("data").hidden=true;
    try{
        const response=await fetch("/v1/admin",{headers:{Authorization:"Bearer "+$("token").value},cache:"no-store"});
        if(!response.ok)throw Error(response.status===401?"Неверный ключ":"Статистика недоступна");
        const a=await response.json();if(current!==serial)return;
        $("numbers").replaceChildren();
        for(const [label,value] of [["24 часа",a.active24h],["7 дней",a.active7d],["30 дней",a.active30d]]){const box=el("div",label);box.append(el("strong",value));$("numbers").append(box);}
        $("asof").textContent="Обновлено: "+new Date(a.asOf).toLocaleString();
        rows($("versions"),a.versions.map(v=>[v.version,v.count]));
        rows($("daily"),a.daily.map(v=>[dayString(v.day),v.version,v.count]));
        const totals=new Map();for(const v of a.daily)totals.set(v.day,(totals.get(v.day)||0)+v.count);
        const max=Math.max(1,...totals.values());$("chart").replaceChildren();
        for(let i=29;i>=0;i--){const day=Math.floor(a.asOf/86400000)-i;const n=totals.get(day)||0;const r=el("div");r.className="row";const bar=el("div");bar.className="bar";bar.style.width=(100*n/max)+"%";r.append(el("span",dayString(day)),bar,el("span",n));$("chart").append(r);}
        $("data").hidden=false;$("status").textContent="";
    }catch(e){if(current===serial)$("status").textContent=e.message;}
};
</script></html>`;

export async function cleanup(env, now = Date.now()) {
    const result = await env.DB.batch([
        env.DB.prepare("DELETE FROM installs WHERE last_seen < ?1").bind(now - RETENTION),
        env.DB.prepare("DELETE FROM activity_days WHERE utc_day < ?1").bind(Math.floor((now - RETENTION) / DAY)),
        env.DB.prepare("DELETE FROM revoked WHERE expires_at <= ?1").bind(now),
    ]);
    if (result.some(r => !r.success)) throw new Error("cleanup failed");
}

// now is injectable for deterministic retention and race tests; production uses server time only.
export async function handle(request, env, ctx, now = Date.now()) {
    try {
        const url = new URL(request.url);
        if (url.protocol !== "https:") return error("https_required", 400);
        if (url.search) return error("query_not_allowed", 400);
        const methods = { "/v1/heartbeat": "POST", "/v1/forget": "POST", "/v1/counts": "GET", "/v1/admin": "GET", "/admin": "GET" };
        if (!Object.hasOwn(methods, url.pathname)) return error("not_found", 404);
        if (methods[url.pathname] !== request.method) {
            return error("method_not_allowed", 405, { allow: methods[url.pathname] });
        }
        switch (url.pathname) {
            case "/v1/heartbeat": return await heartbeat(request, env, now);
            case "/v1/forget": return await forget(request, env, now);
            case "/v1/counts": return await counts(request, env, ctx, now);
            case "/v1/admin": return await admin(request, env, now);
            case "/admin": return new Response(ADMIN_PAGE, { headers: {
                "content-type": "text/html; charset=utf-8",
                "cache-control": "no-store",
                "x-content-type-options": "nosniff",
                "referrer-policy": "no-referrer",
                "content-security-policy": "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; frame-ancestors 'none'; form-action 'none'",
            } });
        }
    } catch {
        // Do not log request content or database errors; the caller can retry.
        return error("unavailable", 503);
    }
}

export default {
    fetch: handle,
    scheduled(_controller, env, ctx) {
        ctx.waitUntil(cleanup(env));
    },
};
