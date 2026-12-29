const json = (data, status = 200) => Response.json(data, { status });
const now = () => Math.floor(Date.now() / 1000);

function random() {
  const bytes = crypto.getRandomValues(new Uint8Array(24));
  return [...bytes].map((b) => b.toString(16).padStart(2, "0")).join("");
}

async function hash(text) {
  const buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

async function telegram(env, method, body) {
  const res = await fetch(`https://api.telegram.org/bot${env.TELEGRAM_BOT_TOKEN}/${method}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  return res.json();
}

async function userFromToken(request, env) {
  const token = (request.headers.get("Authorization") || "").replace("Bearer ", "");
  if (!token) return null;
  const row = await env.DB.prepare("SELECT telegram_user_id FROM sessions WHERE token_hash = ?")
    .bind(await hash(token)).first();
  return row ? row.telegram_user_id : null;
}

async function webhook(request, env) {
  if (!env.TELEGRAM_WEBHOOK_SECRET ||
      request.headers.get("X-Telegram-Bot-Api-Secret-Token") !== env.TELEGRAM_WEBHOOK_SECRET) {
    return json({ error: "forbidden" }, 403);
  }
  const msg = (await request.json()).message;
  if (!msg?.text || msg.chat?.type !== "private") return json({ ok: true });
  if (!msg.text.startsWith("/start ")) {
    if (isGiftAdmin(env, msg.from?.id) && !msg.from.is_bot && msg.chat.id === msg.from.id &&
        Number.isSafeInteger(msg.message_id) && msg.message_id > 0) {
      await giftAdmin(env, msg);
    }
    return json({ ok: true });
  }

  const code = msg.text.slice(7).trim();
  const result = await env.DB.prepare(
    "UPDATE link_requests SET confirmed = 1 WHERE code = ? AND telegram_user_id = ? AND expires_at > ?"
  ).bind(code, msg.from.id, now()).run();

  await telegram(env, "sendMessage", {
    chat_id: msg.chat.id,
    text: result.meta.changes
      ? "Готово. Вернись в настройки Local Premium."
      : "Ссылка устарела или создана для другого аккаунта.",
  });
  return json({ ok: true });
}

// Model icons can reference Telegram artwork. Keep supplying an emoji fallback to older clients.
const modelIcon = "CASE WHEN m.icon LIKE 'tg:%' THEN '🎁' ELSE m.icon END";
const modelSource = "CASE WHEN m.icon LIKE 'tg:%' THEN substr(m.icon, 4) END";
const giftFields = "g.id, g.serial, COALESCE(g.title, m.title) AS title, " + modelIcon + " AS icon, " +
  "g.owner_id, g.maker_id, CASE WHEN g.source_slug LIKE 'base:%' THEN substr(g.source_slug, 6) END AS telegram_gift_id, " +
  "CASE WHEN g.source_slug LIKE 'base:%' THEN NULL ELSE COALESCE(g.source_slug, " + modelSource + ") END AS source_slug, " +
  "g.edition_number, m.edition_size, g.created_at";
const giftJoin = " FROM ml_gifts g JOIN ml_gift_models m ON m.id = g.model_id ";
const giftPageSize = 30;

function validUserId(value) {
  return Number.isSafeInteger(value) && value > 0 && value < 2 ** 52;
}

function isGiftAdmin(env, userId) {
  return validUserId(userId) && String(env.GIFT_ADMIN_TELEGRAM_ID ?? "") === String(userId);
}

const giftAdminActions = {
  "Начислить баллы": { kind: "credit", prompt: "Введи Telegram ID и сумму через пробел. Пример: 123456789 250" },
  "Выдать лимитку": { kind: "issue", prompt: "Введи код серии и Telegram ID через пробел. Пример: aurora 123456789" },
  "Создать серию": { kind: "series", prompt: "Введи код, название, ссылку на подарок Telegram, цену и тираж. Формат: код | название | https://t.me/nft/Название-123 | 120 | 30" },
};
const giftAdminMenu = [["Начислить баллы", "Выдать лимитку"], ["Создать серию"]];
const giftAdminErrors = {
  balance_limit: "Начисление превысит лимит баланса.",
  bad_model: "Лимитированная серия с таким кодом не найдена.",
  sold_out: "Тираж закончился.",
  model_exists: "Такой код уже занят. Выбери другой код серии.",
};

function parseGiftAdminInput(kind, text) {
  const positiveInteger = value => /^[1-9]\d*$/.test(value) ? Number(value) : NaN;
  const validAmount = value => Number.isInteger(value) && value > 0 && value <= 1_000_000_000;
  const validModel = value => /^[a-z0-9_-]{1,32}$/.test(value);
  if (kind === "series") {
    const [model, title, link, priceText, editionText, ...extra] = text.split("|").map(part => part.trim());
    const source = telegramGiftSlug(link);
    const price = positiveInteger(priceText);
    const edition = positiveInteger(editionText);
    if (!model || !validModel(model) || !title || title.length > 48 || /[\p{Cc}\p{Cf}]/u.test(title) ||
        !source || !validAmount(price) ||
        !validAmount(edition) || extra.length) return null;
    return { model, title, icon: `tg:${source}`, price, edition,
      summary: `Создать серию ${title} (${model})? Оформление: https://t.me/nft/${source}\nЦена: ${price}, тираж: ${edition}.` };
  }
  const [first, second, ...extra] = text.split(/\s+/);
  if (!second || extra.length) return null;
  if (kind === "credit") {
    const target = positiveInteger(first);
    const amount = positiveInteger(second);
    if (!validUserId(target) || !validAmount(amount)) return null;
    return { target, amount, summary: `Начислить ${amount} баллов аккаунту ${target}?` };
  }
  const target = positiveInteger(second);
  if (!validModel(first) || !validUserId(target)) return null;
  return { target, model: first, summary: `Выдать один экземпляр серии ${first} аккаунту ${target} без списания баллов?` };
}

function telegramGiftSlug(link) {
  return link?.match(/^(?:(?:https:\/\/)?(?:t\.me|telegram\.me)\/nft\/)?([A-Za-z0-9-]{2,96})$/i)?.[1];
}

async function giftAdmin(env, msg) {
  const db = env.DB;
  const admin = msg.from.id;
  const messageId = msg.message_id;
  const input = msg.text.trim();
  const reply = (text, keyboard = giftAdminMenu) => telegram(env, "sendMessage", {
    chat_id: admin,
    text,
    reply_markup: { keyboard, resize_keyboard: true },
  });

  if (input === "/admin") {
    await reply("Управление подарками materialless. Выбери действие.");
    return;
  }
  if (input === "Отмена" || input === "/cancel" || Object.hasOwn(giftAdminActions, input)) {
    const action = giftAdminActions[input];
    const changed = await db.prepare(
      "INSERT INTO ml_gift_admin_drafts (admin_id, message_id, code, kind, state, expires_at) VALUES (?, ?, ?, ?, ?, ?) " +
      "ON CONFLICT(admin_id) DO UPDATE SET message_id = excluded.message_id, code = excluded.code, " +
      "kind = excluded.kind, state = excluded.state, expires_at = excluded.expires_at, target = NULL, " +
      "amount = NULL, model_id = NULL, title = NULL, icon = NULL, price = NULL, edition_size = NULL " +
      "WHERE excluded.message_id > ml_gift_admin_drafts.message_id RETURNING code"
    ).bind(admin, messageId, crypto.randomUUID(), action?.kind ?? "credit",
      action ? "input" : "cancelled", now() + 300).first();
    if (changed) {
      if (action) await reply(action.prompt, [["Отмена"]]);
      else await reply("Операция отменена.");
    }
    return;
  }

  const confirmation = input.match(/^Подтвердить ([a-f0-9-]{36})$/);
  if (confirmation) {
    try {
      // The state change and its D1 trigger run in one statement, even across Worker instances.
      const applied = await db.prepare(
        "UPDATE ml_gift_admin_drafts SET state = 'done' WHERE admin_id = ? AND code = ? " +
        "AND state = 'confirm' AND expires_at > ? AND message_id < ? RETURNING code"
      ).bind(admin, confirmation[1], now(), messageId).first();
      await reply(applied ? "Готово." : "Подтверждение уже обработано, отменено или истекло.");
    } catch (error) {
      const name = Object.keys(giftAdminErrors).find(code => String(error).includes(code));
      if (!name) throw error;
      await reply(giftAdminErrors[name]);
    }
    return;
  }

  if (input.startsWith("/")) return;
  const draft = await db.prepare(
    "SELECT code, kind FROM ml_gift_admin_drafts WHERE admin_id = ? AND state = 'input' AND expires_at > ? AND message_id < ?"
  ).bind(admin, now(), messageId).first();
  if (!draft) return;
  const values = parseGiftAdminInput(draft.kind, input);
  if (!values) {
    const action = Object.values(giftAdminActions).find(action => action.kind === draft.kind);
    await reply("Проверь формат. " + action.prompt, [["Отмена"]]);
    return;
  }
  const saved = await db.prepare(
    "UPDATE ml_gift_admin_drafts SET message_id = ?, state = 'confirm', expires_at = ?, target = ?, amount = ?, " +
    "model_id = ?, title = ?, icon = ?, price = ?, edition_size = ? WHERE admin_id = ? AND code = ? " +
    "AND state = 'input' AND expires_at > ? AND message_id < ? RETURNING code"
  ).bind(messageId, now() + 300, values.target ?? null, values.amount ?? null, values.model ?? null,
    values.title ?? null, values.icon ?? null, values.price ?? null, values.edition ?? null,
    admin, draft.code, now(), messageId).first();
  if (saved) await reply(values.summary, [[`Подтвердить ${saved.code}`], ["Отмена"]]);
}

async function publicGiftCollection(db, owner, params) {
  if (!validUserId(owner)) return json({ error: "bad_user" }, 400);
  const cursor = Number(params.get("before") ?? Number.MAX_SAFE_INTEGER);
  if (!Number.isSafeInteger(cursor) || cursor <= 0) return json({ error: "bad_cursor" }, 400);
  const badgeQuery = db.prepare("SELECT " + giftFields + giftJoin +
    "JOIN ml_gift_showcase s ON s.gift_id = g.id WHERE s.user_id = ? AND g.owner_id = ?")
    .bind(owner, owner);
  if (params.get("badge") === "1") {
    return json({ badge: await badgeQuery.first() ?? null });
  }
  const [page, badge] = await db.batch([
    db.prepare("SELECT " + giftFields + giftJoin + "WHERE g.owner_id = ? AND g.serial < ? ORDER BY g.serial DESC LIMIT ?")
      .bind(owner, cursor, giftPageSize + 1),
    badgeQuery,
  ]);
  const gifts = page.results.slice(0, giftPageSize);
  const before = page.results.length > giftPageSize ? gifts[giftPageSize - 1].serial : null;
  return json({ gifts, badge: badge.results[0] ?? null, before });
}

async function gifts(request, env, url) {
  const path = url.pathname;
  const method = request.method;
  const db = env.DB;
  if (method === "GET" && path === "/v1/gifts/catalog") {
    const { results } = await db.prepare(
      "SELECT m.id, m.title, " + modelIcon + " AS icon, " + modelSource + " AS source_slug, " +
      "m.price, m.edition_size, m.issued FROM ml_gift_models m ORDER BY m.price, m.id"
    ).all();
    return json({ models: results });
  }

  const publicUser = path.match(/^\/v1\/gifts\/users\/(\d+)$/);
  if (method === "GET" && publicUser) {
    return publicGiftCollection(db, Number(publicUser[1]), url.searchParams);
  }

  const chat = path.match(/^\/v1\/gifts\/chat\/(\d+)$/);
  if (!chat && path !== "/v1/gifts/me" && path !== "/v1/gifts/operate" && path !== "/v1/gifts/give") {
    return json({ error: "not_found" }, 404);
  }
  const actor = Number(await userFromToken(request, env));
  if (!validUserId(actor)) return json({ error: "unauthorized" }, 401);

  if (chat && method === "GET") {
    const peer = Number(chat[1]);
    if (!validUserId(peer) || peer === actor) return json({ error: "bad_recipient" }, 400);
    const { results } = await db.prepare(
      "SELECT d.serial AS delivery_id, d.actor AS sender_id, d.created_at AS sent_at, " +
      giftFields + " FROM ml_gift_deliveries d JOIN ml_gifts g ON d.gift_id = g.id " +
      "JOIN ml_gift_models m ON g.model_id = m.id WHERE (d.actor = ? AND d.target = ?) " +
      "OR (d.actor = ? AND d.target = ?) ORDER BY d.serial DESC LIMIT 20"
    ).bind(actor, peer, peer, actor).all();
    return json({ gifts: results });
  }

  if (path === "/v1/gifts/give" && method === "POST") {
    const { operation_id: operation, target, model, telegram_gift_id: base, title } = await request.json();
    if (typeof operation !== "string" || !/^[a-f0-9-]{36}$/.test(operation)) return json({ error: "bad_operation" }, 400);
    if (!validUserId(target) || target === actor) return json({ error: "bad_recipient" }, 400);
    if (base != null) {
      if (model != null || typeof base !== "string" || !/^-?[1-9]\d{0,18}$/.test(base) ||
          BigInt(base) < -(1n << 63n) || BigInt(base) >= (1n << 63n) ||
          (title != null && (typeof title !== "string" || title.length > 48 || /[\p{Cc}\p{Cf}]/u.test(title)))) {
        return json({ error: "bad_decoration" }, 400);
      }
    } else if (typeof model !== "string" || !/^[a-z0-9_-]{1,32}$/.test(model)) {
      return json({ error: "bad_model" }, 400);
    }

    try {
      await db.prepare(
        "INSERT INTO ml_gift_deliveries(actor, target, operation_id, gift_id, model_id, title, source_slug, created_at) " +
        "VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(actor, operation_id) DO NOTHING"
      ).bind(actor, target, operation, `g${actor}-${operation}`, base == null ? model : "comet",
        base == null ? null : title?.trim() || null, base == null ? null : `base:${base}`, now()).run();
    } catch (error) {
      const name = ["bad_model", "sold_out"].find(code => String(error).includes(code));
      if (name) return json({ error: name }, 409);
      throw error;
    }
    return json({ ok: true });
  }

  if (path !== "/v1/gifts/me" && path !== "/v1/gifts/operate") return json({ error: "not_found" }, 404);

  // The first verified visit grants points once, even if requests arrive in parallel.
  await db.prepare(
    "INSERT INTO ml_gift_operations(actor, operation_id, kind, target, credit, created_at) " +
    "VALUES (?, 'welcome', 'credit', ?, 100, ?) ON CONFLICT(actor, operation_id) DO NOTHING"
  ).bind(actor, actor, now()).run();
  if (method === "GET" && path === "/v1/gifts/me") {
    const [account, history] = await db.batch([
      db.prepare("SELECT balance FROM ml_gift_accounts WHERE user_id = ?").bind(actor),
      db.prepare("SELECT delta, reason, created_at FROM ml_gift_ledger WHERE user_id = ? ORDER BY serial DESC LIMIT 30").bind(actor),
    ]);
    return json({ balance: account.results[0].balance, history: history.results });
  }

  if (method !== "POST" || path !== "/v1/gifts/operate") return json({ error: "not_found" }, 404);
  const { operation_id: operation, kind, model, gift, target, title, source_slug: slug } = await request.json();
  if (typeof operation !== "string" || !/^[a-f0-9-]{36}$/.test(operation) ||
      !["mint", "buy", "send", "wear", "remove"].includes(kind)) {
    return json({ error: "bad_operation" }, 400);
  }
  const issuance = kind === "mint" || kind === "buy";
  if (issuance && (typeof model !== "string" || !/^[a-z0-9_-]{1,32}$/.test(model))) {
    return json({ error: "bad_model" }, 400);
  }
  if (!issuance && kind !== "remove" && (typeof gift !== "string" || !/^g[0-9]+-[a-f0-9-]{36}$/.test(gift))) {
    return json({ error: "bad_gift" }, 400);
  }
  if (kind === "send" && (!validUserId(target) || target === actor)) {
    return json({ error: "bad_recipient" }, 400);
  }
  if (kind === "mint" && ((title != null && (typeof title !== "string" || title.length > 48 || /[\p{Cc}\p{Cf}]/u.test(title))) ||
      (slug != null && (typeof slug !== "string" || !/^[A-Za-z0-9-]{2,96}$/.test(slug))))) {
    return json({ error: "bad_decoration" }, 400);
  }

  try {
    await db.prepare(
      "INSERT INTO ml_gift_operations(actor, operation_id, kind, gift_id, model_id, target, title, source_slug, created_at) " +
      "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(actor, operation_id) DO NOTHING"
    ).bind(actor, operation, kind, issuance ? `g${actor}-${operation}` : gift ?? null,
      issuance ? model : null, kind === "send" ? target : null, kind === "mint" ? title?.trim() || null : null,
      kind === "mint" ? slug ?? null : null, now()).run();
  } catch (error) {
    const name = ["bad_model", "bad_recipient", "not_owner", "sold_out", "insufficient_points"].find(code => String(error).includes(code));
    if (name) return json({ error: name }, name === "not_owner" ? 403 : 409);
    throw error;
  }
  return json({ ok: true });
}

// Only a Telegram-linked account can set its own presentation preference.
// Clients must still verify the selected caption against the signed ownership catalogue.
const sealCaption = /^materialless Supporter #[0-9]{4,9} · [0-9]{4}-[0-9]{2}-[0-9]{2}(?: · (NewYear2027|Orbit|GuitarYui|GuitarMio|GuitarAzusa))?$/;
function sealKind(caption) {
  if (typeof caption !== "string") return null;
  const match = sealCaption.exec(caption);
  return match && match[0] === caption ? match[1] || "Supporter" : null;
}

// A separate campaign-only P-256 issuer; never use the offline catalogue key.
const newYearStart = Date.parse("2026-12-31T00:00:00Z");
const newYearEnd = Date.parse("2027-01-08T00:00:00Z");
function newYearState(env, timestamp) {
  return { server_time: timestamp, starts_at: newYearStart, ends_at: newYearEnd,
    configured: Boolean(env.NEW_YEAR_ISSUER_PKCS8) };
}
async function newYearKey(env) {
  if (typeof env.NEW_YEAR_ISSUER_PKCS8 !== "string" || !env.NEW_YEAR_ISSUER_PKCS8) return null;
  try {
    return await crypto.subtle.importKey("pkcs8", Uint8Array.from(atob(env.NEW_YEAR_ISSUER_PKCS8), c => c.charCodeAt(0)),
      { name: "ECDSA", namedCurve: "P-256" }, false, ["sign"]);
  } catch {
    return null;
  }
}
function newYearMessage(row) {
  return `materialless-new-year-2027-v1\n${row.telegram_user_id}\n${row.serial}\n${row.issued_on}`;
}
async function signNewYear(key, row) {
  // Web Crypto emits IEEE P1363 (r || s). Android's SHA256withECDSA expects DER.
  const raw = new Uint8Array(await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, key,
    new TextEncoder().encode(newYearMessage(row))));
  if (raw.length !== 64) throw new Error("Invalid campaign signature");
  const integer = bytes => {
    let first = 0;
    while (first < bytes.length - 1 && bytes[first] === 0) first++;
    const value = [...bytes.slice(first)];
    if (value[0] & 0x80) value.unshift(0);
    return [2, value.length, ...value];
  };
  const pair = [...integer(raw.slice(0, 32)), ...integer(raw.slice(32))];
  return btoa(String.fromCharCode(0x30, pair.length, ...pair));
}
const newYearRows = "SELECT c.telegram_user_id, c.serial, c.issued_on, p.cursor, p.signature " +
  "FROM ml_new_year_claims c JOIN ml_new_year_publications p ON p.serial = c.serial ";

async function newYearClaim(request, env, url) {
  const db = env.DB;
  const timestamp = Date.now();
  const status = newYearState(env, timestamp);
  if (request.method === "GET" && url.pathname === "/v1/seals/new-year") {
    const after = Number(url.searchParams.get("after") || 0);
    if (!Number.isSafeInteger(after) || after < 0) return json({ error: "bad_cursor" }, 400);
    status.configured = Boolean(await newYearKey(env));
    const { results } = await db.prepare(newYearRows + "WHERE p.cursor > ? ORDER BY p.cursor LIMIT 151").bind(after).all();
    const page = results.slice(0, 150);
    return json({ ...status, grants: page, after: results.length > 150 ? page.at(-1).cursor : null });
  }
  if (request.method !== "POST" || url.pathname !== "/v1/seals/new-year/claim") return json({ error: "not_found" }, 404);
  const owner = Number(await userFromToken(request, env));
  if (!validUserId(owner)) return json({ error: "unauthorized" }, 401);
  const body = await request.json().catch(() => null);
  if (!body || Array.isArray(body) || typeof body !== "object" || Object.keys(body).length) return json({ error: "bad_request" }, 400);
  const published = () => db.prepare(newYearRows + "WHERE c.telegram_user_id = ?").bind(owner).first();
  let grant = await published();
  if (grant) return json({ ...status, grant });
  let row = await db.prepare("SELECT telegram_user_id, serial, issued_on FROM ml_new_year_claims WHERE telegram_user_id = ?").bind(owner).first();
  if (row?.serial === 1) return json({ error: "already_owned" }, 409);
  if (!row && (timestamp < newYearStart || timestamp >= newYearEnd)) return json({ error: "campaign_closed" }, 409);
  const key = await newYearKey(env);
  if (!key) return json({ error: "campaign_unavailable" }, 503);
  // One atomic allocation per authenticated account. Duplicate retries after a
  // lost response reuse its immutable row, even after the event has closed.
  if (!row) {
    await db.prepare("INSERT INTO ml_new_year_claims (telegram_user_id, issued_on) " +
      "SELECT ?, ? WHERE ? >= ? AND ? < ? AND NOT EXISTS (SELECT 1 FROM ml_new_year_claims WHERE telegram_user_id = ?) " +
      "ON CONFLICT(telegram_user_id) DO NOTHING")
      .bind(owner, new Date(timestamp).toISOString().slice(0, 10), timestamp, newYearStart, timestamp, newYearEnd, owner).run();
    row = await db.prepare("SELECT telegram_user_id, serial, issued_on FROM ml_new_year_claims WHERE telegram_user_id = ?").bind(owner).first();
  }
  if (!row || row.serial < 2) return json({ error: "campaign_closed" }, 409);
  const signature = await signNewYear(key, row);
  await db.prepare("INSERT INTO ml_new_year_publications (serial, signature) VALUES (?, ?) ON CONFLICT(serial) DO NOTHING")
    .bind(row.serial, signature).run();
  grant = await published();
  if (!grant) return json({ error: "campaign_unavailable" }, 503);
  return json({ ...status, grant });
}

async function sealPreferences(request, env, url) {
  if (request.method === "GET" && url.pathname === "/v1/seals/preferences") {
    const after = Number(url.searchParams.get("after") || 0);
    if (after !== 0 && !validUserId(after)) return json({ error: "bad_cursor" }, 400);
    const { results } = await env.DB.prepare(
      "SELECT telegram_user_id, caption, profile_captions FROM ml_seal_preferences WHERE telegram_user_id > ? ORDER BY telegram_user_id LIMIT 151"
    ).bind(after).all();
    const page = results.slice(0, 150);
    return json({
      preferences: page.map(row => ({ telegram_user_id: row.telegram_user_id, caption: row.caption,
        profile: row.profile_captions == null ? null : JSON.parse(row.profile_captions) })),
      after: results.length > 150 ? page.at(-1).telegram_user_id : null
    });
  }
  if (request.method !== "POST" || url.pathname !== "/v1/seals/me") return json({ error: "not_found" }, 404);
  const owner = Number(await userFromToken(request, env));
  if (!validUserId(owner)) return json({ error: "unauthorized" }, 401);
  const body = await request.json();
  if (!body || Object.keys(body).length !== 1) return json({ error: "bad_caption" }, 400);
  if (Object.hasOwn(body, "caption") && sealKind(body.caption)) {
    await env.DB.prepare(
      "INSERT INTO ml_seal_preferences (telegram_user_id, caption) VALUES (?, ?) " +
      "ON CONFLICT(telegram_user_id) DO UPDATE SET caption = excluded.caption"
    ).bind(owner, body.caption).run();
    return json({ ok: true, caption: body.caption });
  }
  if (Object.hasOwn(body, "profile") && Array.isArray(body.profile) && body.profile.length <= 3) {
    const kinds = body.profile.map(sealKind);
    if (kinds.includes(null) || new Set(kinds).size !== kinds.length) return json({ error: "bad_profile" }, 400);
    await env.DB.prepare(
      "INSERT INTO ml_seal_preferences (telegram_user_id, profile_captions) VALUES (?, ?) " +
      "ON CONFLICT(telegram_user_id) DO UPDATE SET profile_captions = excluded.profile_captions"
    ).bind(owner, JSON.stringify(body.profile)).run();
    return json({ ok: true, profile: body.profile });
  }
  return json({ error: "bad_caption" }, 400);
}

async function reactions(request, env, path) {
  const match = /^\/v1\/reactions\/([1-9][0-9]*)$/.exec(path);
  if (!match || !["GET", "POST"].includes(request.method)) return json({ error: "not_found" }, 404);
  const actor = Number(await userFromToken(request, env));
  if (!validUserId(actor)) return json({ error: "unauthorized" }, 401);
  const peer = Number(match[1]);
  if (!validUserId(peer) || peer === actor) return json({ error: "bad_recipient" }, 400);

  if (request.method === "GET") {
    const { results } = await env.DB.prepare(
      `SELECT actor, message_key AS message, emoji FROM local_reactions
        WHERE (actor = ? AND peer = ?) OR (actor = ? AND peer = ?)
        ORDER BY updated_at DESC, actor, message_key LIMIT 200`
    ).bind(actor, peer, peer, actor).all();
    return json({ reactions: results });
  }

  const body = await request.json().catch(() => null);
  if (typeof body?.message !== "string" || !/^[0-9a-f]{64}$/.test(body.message) ||
      (body.emoji !== null && (typeof body.emoji !== "string" || !/^-?[1-9][0-9]{0,18}$/.test(body.emoji) ||
        BigInt(body.emoji) > 9223372036854775807n || BigInt(body.emoji) < -9223372036854775808n))) {
    return json({ error: "bad_reaction" }, 400);
  }
  if (body.emoji === null) {
    await env.DB.prepare("DELETE FROM local_reactions WHERE actor = ? AND peer = ? AND message_key = ?")
      .bind(actor, peer, body.message).run();
  } else {
    await env.DB.prepare(
      `INSERT INTO local_reactions (actor, peer, message_key, emoji, updated_at) VALUES (?, ?, ?, ?, ?)
        ON CONFLICT (actor, peer, message_key) DO UPDATE SET emoji = excluded.emoji, updated_at = excluded.updated_at`
    ).bind(actor, peer, body.message, body.emoji, Date.now()).run();
  }
  return json({ ok: true });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname;
    const method = request.method;

    try {
      if (path.startsWith("/v1/reactions/")) return await reactions(request, env, path);
      if (path.startsWith("/v1/gifts/")) return await gifts(request, env, url);
      if (path === "/v1/seals/new-year" || path === "/v1/seals/new-year/claim") return await newYearClaim(request, env, url);
      if (path.startsWith("/v1/seals/")) return await sealPreferences(request, env, url);

      // Разовая установка вебхука
      if (method === "POST" && path === "/telegram/setup") {
        if (!env.TELEGRAM_WEBHOOK_SECRET ||
            request.headers.get("X-Telegram-Bot-Api-Secret-Token") !== env.TELEGRAM_WEBHOOK_SECRET) {
          return json({ error: "forbidden" }, 403);
        }
        return json(await telegram(env, "setWebhook", {
          url: `${url.origin}/telegram/webhook`,
          secret_token: env.TELEGRAM_WEBHOOK_SECRET,
          allowed_updates: ["message"],
        }));
      }

      if (method === "POST" && path === "/telegram/webhook") return await webhook(request, env);

      if (method === "POST" && path === "/v1/link/start") {
        const id = Number((await request.json()).telegram_user_id);
        if (!Number.isSafeInteger(id) || id <= 0) return json({ error: "bad id" }, 400);
        const code = random();
        const secret = random();
        await env.DB.batch([
          env.DB.prepare("DELETE FROM link_requests WHERE expires_at < ?").bind(now()),
          env.DB.prepare(
            "INSERT INTO link_requests (code, secret_hash, telegram_user_id, expires_at) VALUES (?, ?, ?, ?)"
          ).bind(code, await hash(secret), id, now() + 300),
        ]);
        return json({ code, secret });
      }

      if (method === "POST" && path === "/v1/link/finish") {
        const { secret } = await request.json();
        const row = await env.DB.prepare(
          "DELETE FROM link_requests WHERE secret_hash = ? AND confirmed = 1 AND expires_at > ? RETURNING telegram_user_id"
        ).bind(await hash(String(secret)), now()).first();
        if (!row) return json({ error: "not confirmed" }, 409);
        const token = random();
        await env.DB.prepare(
          "INSERT INTO sessions (token_hash, telegram_user_id, created_at) VALUES (?, ?, ?)"
        ).bind(await hash(token), row.telegram_user_id, now()).run();
        return json({ token });
      }

      if (method === "GET" && path === "/v1/me/capabilities") {
        const id = Number(await userFromToken(request, env));
        if (!validUserId(id)) return json({ error: "unauthorized" }, 401);
        const owner = String(env.BADGE_ADMIN_TELEGRAM_ID ?? "").trim();
        return Response.json({ badge_admin: String(id) === owner }, {
          headers: { "Cache-Control": "no-store" },
        });
      }

      if (path === "/v1/me/appearance" && (method === "PUT" || method === "DELETE")) {
        const id = await userFromToken(request, env);
        if (!id) return json({ error: "unauthorized" }, 401);

        if (method === "DELETE") {
          await env.DB.prepare("DELETE FROM profiles WHERE telegram_user_id = ?").bind(id).run();
          return json({ ok: true });
        }

        const b = await request.json();
        const color = Number.isInteger(b.profile_color_id) ? b.profile_color_id : null;
        const emoji = /^\d{1,20}$/.test(String(b.profile_emoji_id)) ? String(b.profile_emoji_id) : null;
        const saveProfile = env.DB.prepare(
          "INSERT INTO profiles (telegram_user_id, profile_color_id, profile_emoji_id, show_premium_icon, updated_at) VALUES (?, ?, ?, ?, ?) " +
          "ON CONFLICT(telegram_user_id) DO UPDATE SET profile_color_id = excluded.profile_color_id, " +
          "profile_emoji_id = excluded.profile_emoji_id, show_premium_icon = excluded.show_premium_icon, updated_at = excluded.updated_at"
        ).bind(id, color, emoji, b.show_premium_icon === true ? 1 : 0, now());

        if (!Object.hasOwn(b, "emoji_status_id")) {
          // Older clients can still change their color without clearing a published status.
          await saveProfile.run();
        } else {
          const status = b.emoji_status_id;
          if (status !== null && (typeof status !== "string" ||
              !/^[1-9]\d{0,18}$/.test(status) ||
              (status.length === 19 && status > "9223372036854775807"))) {
            return json({ error: "bad emoji status id" }, 400);
          }
          const until = b.emoji_status_until;
          if (until != null && (!Number.isInteger(until) || until < 0 || until > 2147483647)) {
            return json({ error: "bad emoji status expiry" }, 400);
          }
          const saveStatus = status === null || (until > 0 && until <= now())
            ? env.DB.prepare("DELETE FROM profile_emoji_statuses WHERE telegram_user_id = ?").bind(id)
            : env.DB.prepare(
                "INSERT INTO profile_emoji_statuses (telegram_user_id, emoji_status_id, emoji_status_until) VALUES (?, ?, ?) " +
                "ON CONFLICT(telegram_user_id) DO UPDATE SET emoji_status_id = excluded.emoji_status_id, " +
                "emoji_status_until = excluded.emoji_status_until"
              ).bind(id, status, until || null);
          await env.DB.batch([saveProfile, saveStatus]);
        }
        return json({ ok: true, appearance_version: 2 });
      }

      const match = path.match(/^\/v1\/profiles\/(\d+)$/);
      if (method === "GET" && match) {
        const row = await env.DB.prepare(
          "SELECT p.profile_color_id, CAST(p.profile_emoji_id AS TEXT) AS profile_emoji_id, " +
          "p.show_premium_icon, p.updated_at, s.emoji_status_id, s.emoji_status_until " +
          "FROM profiles p LEFT JOIN profile_emoji_statuses s ON p.telegram_user_id = s.telegram_user_id " +
          "AND (s.emoji_status_until IS NULL OR s.emoji_status_until > ?) WHERE p.telegram_user_id = ?"
        ).bind(now(), Number(match[1])).first();
        return row ? json(row) : json({ error: "not found" }, 404);
      }

      return json({ error: "not found" }, 404);
    } catch (e) {
      console.error(e);
      return json({ error: "server error" }, 500);
    }
  },
};
