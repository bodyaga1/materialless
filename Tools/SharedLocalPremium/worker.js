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

// Mirror the Android public presentation codecs. Limit fields to bounded integers.
const designFields = ["design_style", "design_shape", "design_frame", "design_crop", "design_palette", "design_hide_star"];
function validProfileDesign(body) {
  if (!body || Object.keys(body).length !== designFields.length ||
      !designFields.every(key => Object.hasOwn(body, key) && Number.isSafeInteger(body[key]) && body[key] >= 0)) return false;
  const { design_style: style, design_shape: shape, design_frame: frame, design_crop: crop,
    design_palette: palette, design_hide_star: hide } = body;
  if (style >= 1 << 22 || (style & 512) !== 0 || ((style >> 2) & 7) === 7) return false;
  const secondary = (style >> 11) & 7, layers = (style >> 14) & 255;
  if (layers !== 0) {
    if ((layers & (layers - 1)) === 0 || (style & (3 | 1024 | (7 << 11))) !== 0) return false;
  } else if (secondary !== 0 && (!(style & 1024) || secondary > 4 || secondary - 1 === (style & 3))) return false;
  if (shape >= 54 || [4, 8, 11, 15, 16, 17, 18, 19, 20, 21, 22, 23, 27, 29].includes(shape)) return false;
  if (frame > 0x7fffffff || (frame >>> 29) > 2 || ((frame >>> 25) & 15) < 2 || ((frame >>> 25) & 15) > 10) return false;
  const color = frame & 0x1ffffff;
  if (color > 1 && color < 0x1000000) return false;
  return crop <= 8120600 && (crop >= 40401 || crop === 20200) && palette <= 1 && hide <= 1;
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
const sealCaption = /^materialless Supporter #([0-9]{4,9}) · ([0-9]{4}-[0-9]{2}-[0-9]{2})(?: · (NewYear2027|Orbit|GuitarYui|GuitarMio|GuitarAzusa|Pioneer|SupporterGold|SupporterDiamond|SupporterSilver|ClaudeOrange))?$/;
function sealKind(caption) {
  if (typeof caption !== "string") return null;
  const match = sealCaption.exec(caption);
  if (!match || match[0] !== caption) return null;
  const serial = Number(match[1]);
  const date = new Date(match[2] + "T00:00:00Z");
  if (String(serial).padStart(4, "0") !== match[1] ||
      !Number.isFinite(date.getTime()) || date.toISOString().slice(0, 10) !== match[2] || date.getUTCFullYear() < 2000) return null;
  return match[3] || "Supporter";
}

// A separate campaign-only P-256 issuer; never use the offline catalogue key.
const newYearStart = Date.parse("2026-12-31T00:00:00Z");
const newYearEnd = Date.parse("2027-01-15T00:00:00Z");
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

function readSealProfile(value, limit) {
  if (value == null) return null;
  try {
    const profile = JSON.parse(value);
    if (!Array.isArray(profile) || profile.length > 4) return null;
    const kinds = profile.map(sealKind);
    return kinds.includes(null) || new Set(kinds).size !== kinds.length ? null : profile.slice(0, limit);
  } catch { return null; }
}

function validShowcase(rows, captions) {
  if ((rows !== 1 && rows !== 2) || !Array.isArray(captions) || captions.length > rows * 4) return false;
  const kinds = captions.map(sealKind);
  return !kinds.includes(null) && new Set(kinds).size === kinds.length;
}

// A missing row is a legacy choice, but malformed explicit choices must
// never expose other seals by falling back to the public showcase.
function readOrbitCaptions(raw) {
  if (raw == null) return undefined;
  try {
    const captions = JSON.parse(raw);
    return validShowcase(2, captions) ? captions : [];
  } catch { return []; }
}

async function sealShowcases(request, env, url) {
  const orbitLimit = url.searchParams.get("orbit_limit") === "8";
  if (request.method === "GET" && url.pathname === "/v1/seals/showcases") {
    const after = Number(url.searchParams.get("after") || 0);
    if (after !== 0 && !validUserId(after)) return json({ error: "bad_cursor" }, 400);
    // Two eight-seal arrays require a smaller page. Installed clients
    // retain the previous response shape and limit.
    const limit = orbitLimit ? 30 : 60;
    const { results } = await env.DB.prepare(orbitLimit ?
      "SELECT s.telegram_user_id, s.rows, s.captions, s.hidden, s.orbit, o.captions AS orbit_captions FROM ml_seal_showcases s " +
      "LEFT JOIN ml_seal_orbit_choices o ON o.telegram_user_id = s.telegram_user_id WHERE s.telegram_user_id > ? ORDER BY s.telegram_user_id LIMIT 31"
      : "SELECT telegram_user_id, rows, captions, hidden, orbit FROM ml_seal_showcases WHERE telegram_user_id > ? ORDER BY telegram_user_id LIMIT 61"
    ).bind(after).all();
    const page = results.slice(0, limit);
    return json({
      showcases: page.map(row => {
        let captions;
        try { captions = JSON.parse(row.captions); } catch { captions = null; }
        // Corrupt historical preferences must not expose hidden seals.
        const valid = validShowcase(row.rows, captions);
        const choice = { telegram_user_id: row.telegram_user_id, rows: valid ? row.rows : 2,
          hidden: row.hidden === 1 || !valid, orbit: valid && row.orbit === 1, captions: valid ? captions : [] };
        if (orbitLimit && row.orbit_captions != null) choice.orbit_captions = readOrbitCaptions(row.orbit_captions);
        return choice;
      }),
      after: results.length > limit ? page.at(-1).telegram_user_id : null
    });
  }
  if (request.method !== "POST" || url.pathname !== "/v1/seals/showcases/me") return json({ error: "not_found" }, 404);
  const owner = Number(await userFromToken(request, env));
  if (!validUserId(owner)) return json({ error: "unauthorized" }, 401);
  const body = await request.json();
  const hasHidden = body && Object.hasOwn(body, "hidden");
  const hasOrbit = body && Object.hasOwn(body, "orbit");
  const hasOrbitCaptions = body && Object.hasOwn(body, "orbit_captions");
  if (!body || Object.keys(body).length !== 2 + Number(hasHidden) + Number(hasOrbit) + Number(hasOrbitCaptions)
      || hasHidden && typeof body.hidden !== "boolean" || hasOrbit && typeof body.orbit !== "boolean"
      || hasOrbitCaptions && !validShowcase(2, body.orbit_captions)
      || !validShowcase(body.rows, body.captions)) {
    return json({ error: "bad_showcase" }, 400);
  }
  const hidden = hasHidden ? Number(body.hidden) : null;
  const orbit = hasOrbit ? Number(body.orbit) : null;
  const update = env.DB.prepare(
    "INSERT INTO ml_seal_showcases (telegram_user_id, rows, captions, hidden, orbit) VALUES (?, ?, ?, COALESCE(?, 0), COALESCE(?, 0)) " +
    "ON CONFLICT(telegram_user_id) DO UPDATE SET rows = excluded.rows, captions = excluded.captions, " +
    "hidden = COALESCE(?, ml_seal_showcases.hidden), orbit = COALESCE(?, ml_seal_showcases.orbit) RETURNING hidden, orbit"
  ).bind(owner, body.rows, JSON.stringify(body.captions), hidden, orbit, hidden, orbit);
  // A single atomic D1 batch when writing both choices or reading back
  // a previously saved independent choice. Old clients never erase it.
  if (hasOrbitCaptions || orbitLimit) {
    const writes = [update];
    if (hasOrbitCaptions) writes.push(env.DB.prepare(
      "INSERT INTO ml_seal_orbit_choices (telegram_user_id, captions) VALUES (?, ?) " +
      "ON CONFLICT(telegram_user_id) DO UPDATE SET captions = excluded.captions"
    ).bind(owner, JSON.stringify(body.orbit_captions)));
    writes.push(env.DB.prepare("SELECT captions FROM ml_seal_orbit_choices WHERE telegram_user_id = ?").bind(owner));
    const result = await env.DB.batch(writes);
    const stored = result[0].results[0];
    const savedOrbit = readOrbitCaptions(result.at(-1).results[0]?.captions);
    const choice = { ok: true, rows: body.rows, captions: body.captions, hidden: stored.hidden === 1, orbit: stored.orbit === 1 };
    if (savedOrbit !== undefined) choice.orbit_captions = savedOrbit;
    return json(choice);
  }
  const stored = await update.first();
  return json({ ok: true, rows: body.rows, captions: body.captions, hidden: stored.hidden === 1, orbit: stored.orbit === 1 });
}

async function sealPreferences(request, env, url) {
  if (request.method === "GET" && url.pathname === "/v1/seals/preferences") {
    const after = Number(url.searchParams.get("after") || 0);
    if (after !== 0 && !validUserId(after)) return json({ error: "bad_cursor" }, 400);
    const { results } = await env.DB.prepare(
      "SELECT telegram_user_id, caption, profile_captions FROM ml_seal_preferences WHERE telegram_user_id > ? ORDER BY telegram_user_id LIMIT 151"
    ).bind(after).all();
    const page = results.slice(0, 150);
    // Installed clients parse only three slots. Return their ordered prefix,
    // never an overlong array that would discard the entire preference.
    const profileLimit = url.searchParams.get("profile_limit") === "4" ? 4 : 3;
    return json({
      preferences: page.map(row => ({ telegram_user_id: row.telegram_user_id, caption: row.caption,
        profile: readSealProfile(row.profile_captions, profileLimit) })),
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
  if (Object.hasOwn(body, "profile") && Array.isArray(body.profile) && body.profile.length <= 4) {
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

// Owner-catalogue-backed collectible transfers. This authority is separate
// from the New Year issuer and never receives the offline catalogue signing key.
const transferCatalogueKey = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEercGP/xx4zF2BIZuZh+GhRvWyUGrYItLkSjvxa23QhQ7NQ0+Ydy8VeeUiIcfTDL9NkeW+n50RcmHILyJGkELDQ==";
const transferCatalogueUrl = "https://raw.githubusercontent.com/bodyaga1/materialless-badges/main/badges.json";
const transferOfferId = /^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/;
const transferCaption = /^materialless Supporter #([0-9]{4,9}) · ([0-9]{4}-[0-9]{2}-[0-9]{2}) · (Orbit|GuitarYui|GuitarMio|GuitarAzusa)$/;
const transferCache = new WeakMap(); // separate D1 bindings, bounded per isolate
const transferMaxAssets = 300;       // fits the Android 64 KiB response limit
const transferMaxOrigins = 2000;
const transferProofLifetime = 90_000;
const transferOfferLifetime = 24 * 60 * 60_000;
const transferBase64 = bytes => btoa(String.fromCharCode(...bytes));
const transferBytes = text => Uint8Array.from(atob(text), ch => ch.charCodeAt(0));
function transferSeal(caption, allowReserved = false) {
  const match = typeof caption === "string" && transferCaption.exec(caption);
  if (!match || match[0] !== caption) return null;
  const serial = Number(match[1]);
  const date = new Date(match[2] + "T00:00:00Z");
  if ((!allowReserved && serial < 1) || String(serial).padStart(4, "0") !== match[1] ||
      !Number.isFinite(date.getTime()) || date.toISOString().slice(0, 10) !== match[2] || date.getUTCFullYear() < 2000) return null;
  return { kind: match[3], serial };
}
function signedLong(value) {
  if (typeof value !== "string" || !/^-?(0|[1-9][0-9]*)$/.test(value)) throw new Error("bad_catalogue");
  const x = BigInt(value);
  if (x < -(1n << 63n) || x >= 1n << 63n) throw new Error("bad_catalogue");
  return x;
}
function cleanBadgeText(value) {
  if (value == null) return "";
  if (typeof value !== "string") throw new Error("bad_catalogue");
  return value.replace(/[\n\r|]/g, " ").replace(/^[\x00-\x20]+|[\x00-\x20]+$/g, "");
}
function transferDerToRaw(signature) {
  const b = transferBytes(signature);
  if (b.length < 8 || b.length > 72 || b[0] !== 0x30 || b[1] !== b.length - 2) throw new Error("bad_catalogue_signature");
  let p = 2;
  const raw = new Uint8Array(64);
  for (let part = 0; part < 2; part++) {
    if (b[p++] !== 2) throw new Error("bad_catalogue_signature");
    let n = b[p++];
    if (!n || n > 33 || p + n > b.length || b[p] & 0x80) throw new Error("bad_catalogue_signature");
    if (n > 1 && b[p] === 0) {
      if (!(b[p + 1] & 0x80)) throw new Error("bad_catalogue_signature");
      p++; n--;
    }
    if (n > 32) throw new Error("bad_catalogue_signature");
    raw.set(b.slice(p, p + n), part * 32 + 32 - n);
    p += n;
  }
  if (p !== b.length) throw new Error("bad_catalogue_signature");
  return raw;
}
function transferRawToDer(raw) {
  if (raw.length !== 64) throw new Error("bad_transfer_signature");
  const integer = bytes => {
    let first = 0;
    while (first < bytes.length - 1 && bytes[first] === 0) first++;
    const value = [...bytes.slice(first)];
    if (value[0] & 0x80) value.unshift(0);
    return [2, value.length, ...value];
  };
  const pair = [...integer(raw.slice(0, 32)), ...integer(raw.slice(32))];
  return transferBase64(Uint8Array.from([0x30, pair.length, ...pair]));
}
async function transferIssuer(env) {
  try {
    if (typeof env.SEAL_TRANSFER_ISSUER_PKCS8 !== "string" || !env.SEAL_TRANSFER_ISSUER_PKCS8) return null;
    // Explicitly refuse accidentally provisioning the existing campaign secret.
    if (env.SEAL_TRANSFER_ISSUER_PKCS8 === env.NEW_YEAR_ISSUER_PKCS8) return null;
    return await crypto.subtle.importKey("pkcs8", transferBytes(env.SEAL_TRANSFER_ISSUER_PKCS8),
      { name: "ECDSA", namedCurve: "P-256" }, false, ["sign"]);
  } catch { return null; }
}
async function boundedCatalogue(response) {
  if (!response.ok || !response.body || Number(response.headers.get("content-length")) > 524288) throw new Error("catalogue_unavailable");
  const reader = response.body.getReader(), decoder = new TextDecoder("utf-8", { fatal: true });
  let size = 0, text = "";
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      size += value.byteLength;
      if (size > 524288) throw new Error("catalogue_too_large");
      text += decoder.decode(value, { stream: true });
    }
    return text + decoder.decode();
  } finally { await reader.cancel().catch(() => {}); }
}
async function verifyTransferCatalogue(text) {
  // JSON.parse loses Long.MIN_VALUE-derived guitar extension IDs. Preserve
  // integer lexemes as strings BEFORE parsing; quoted strings are untouched.
  const data = JSON.parse(text.replace(/("(?:[^"\\]|\\.)*")|(-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?)/g,
    (match, quoted, number) => quoted ?? JSON.stringify(number)));
  const revision = Number(signedLong(data.updated));
  if (!Number.isSafeInteger(revision) || revision <= 0 || !Array.isArray(data.users) || data.users.length > 5000
      || typeof data.sig !== "string" || data.sig.length > 104) throw new Error("bad_catalogue");
  const wire = [], ids = new Set();
  for (const user of data.users) {
    const id = signedLong(user.id);
    if (ids.has(id)) throw new Error("bad_catalogue");
    ids.add(id);
    const raw = Array.isArray(user.badges) && user.badges.length ? user.badges : [user];
    if (raw.length > 3) throw new Error("bad_catalogue");
    wire.push({ id, badges: raw.map(b => ({ doc: signedLong(b.doc), text: cleanBadgeText(b.text) })) });
  }
  wire.sort((a,b) => a.id < b.id ? -1 : a.id > b.id ? 1 : 0);
  const message = "materialless-badges-v1\n" + revision + "\n" + wire.map(row =>
    row.id + row.badges.map(b => "|" + b.doc + "|" + b.text).join("") + "\n").join("");
  const key = await crypto.subtle.importKey("spki", transferBytes(transferCatalogueKey), { name:"ECDSA", namedCurve:"P-256" }, false, ["verify"]);
  if (!await crypto.subtle.verify({ name:"ECDSA", hash:"SHA-256" }, key, transferDerToRaw(data.sig), new TextEncoder().encode(message)))
    throw new Error("bad_catalogue_signature");
  const limit = 1n << 52n, overflow = -(1n << 63n) + 2n * limit;
  const candidates = [], bySerial = new Map(), byOwner = new Map();
  for (const row of wire) {
    const guitarExtension = row.id > overflow && row.id < overflow + limit;
    const owner = Number(guitarExtension ? row.id - overflow : row.id);
    if (!validUserId(owner) || !guitarExtension && (row.id <= 0n || row.id >= limit)) continue;
    for (const b of row.badges) {
      const seal = b.doc === 0n && transferSeal(b.text, true);
      if (!seal || guitarExtension !== seal.kind.startsWith("Guitar")) continue;
      const item = { asset: owner + "|" + b.text, origin: owner, caption: b.text, ...seal };
      candidates.push(item);
      const serial = seal.kind + "|" + seal.serial, slot = owner + "|" + seal.kind;
      bySerial.set(serial, (bySerial.get(serial) || 0) + 1);
      byOwner.set(slot, (byOwner.get(slot) || 0) + 1);
    }
  }
  const verified = candidates.filter(o => bySerial.get(o.kind + "|" + o.serial) === 1 && byOwner.get(o.origin + "|" + o.kind) === 1);
  const reserved = verified.filter(o => o.serial === 0).map(o => ({owner:o.origin,kind:o.kind}));
  const origins = verified.filter(o => o.serial > 0);
  if (origins.length > transferMaxOrigins) throw new Error("catalogue_too_large");
  return { revision, digest: await hash(message), origins, reserved };
}
function transferStateCache(db) {
  let cache = transferCache.get(db);
  if (!cache) { cache = {}; transferCache.set(db, cache); }
  return cache;
}
async function transferHead(db) {
  return db.prepare("SELECT revision, digest, version FROM ml_seal_transfer_head WHERE singleton = 1").first();
}
async function syncTransferCatalogue(db, fresh) {
  const cache = transferStateCache(db), started = Date.now();
  let catalogue = !fresh && cache.catalogue && started - cache.catalogueFetched < 30_000 ? cache.catalogue : null;
  if (!catalogue) {
    // Every mutation verifies a fresh owner signature; a signed but older
    // catalogue cannot replace a newer observed revision (rollback fence).
    const response = await fetch(transferCatalogueUrl + "?ml_transfer=" + started,
      { headers: { "Cache-Control":"no-cache" }, redirect:"manual", cf:{cacheTtl:0, cacheEverything:false} });
    catalogue = await verifyTransferCatalogue(await boundedCatalogue(response));
    cache.catalogue = catalogue;
    cache.catalogueFetched = started;
  }
  const { revision, digest, origins, reserved } = catalogue;
  let head = await transferHead(db);
  if (head?.revision === revision && head.digest === digest) return catalogue;
  if (head && head.revision >= revision) throw new Error("stale_catalogue");
  // Atomic head fence: an overlapping request fetching an older snapshot
  // does not mutate origins, invalidate assets, or cancel offers.
  const fence = "EXISTS (SELECT 1 FROM ml_seal_transfer_head WHERE singleton=1 AND revision=? AND digest=?)";
  await db.batch([
    db.prepare("INSERT INTO ml_seal_transfer_head(singleton,revision,digest,version) VALUES(1,?,?,1) " +
      "ON CONFLICT(singleton) DO UPDATE SET revision=excluded.revision,digest=excluded.digest,version=ml_seal_transfer_head.version+1 " +
      "WHERE excluded.revision>ml_seal_transfer_head.revision").bind(revision,digest),
    db.prepare("DELETE FROM ml_seal_transfer_origins WHERE " + fence).bind(revision,digest),
    db.prepare("INSERT INTO ml_seal_transfer_origins(asset,origin,caption,kind,serial) " +
      "SELECT json_extract(value,'$.asset'),json_extract(value,'$.origin'),json_extract(value,'$.caption'),json_extract(value,'$.kind'),json_extract(value,'$.serial') " +
      "FROM json_each(?) WHERE " + fence).bind(JSON.stringify(origins),revision,digest),
    // Revocation or reassignment of the root grant permanently disables the
    // overlay; an old proof cannot resurrect if the exact root is re-added.
    db.prepare("UPDATE ml_seal_transfer_ledger SET invalidated=1 WHERE invalidated=0 AND " + fence +
      " AND NOT EXISTS (SELECT 1 FROM ml_seal_transfer_origins o WHERE o.asset=ml_seal_transfer_ledger.asset)").bind(revision,digest),
    // A subsequently issued official same-kind seal has priority; never
    // display two or let a conflicting overlay move to another recipient.
    db.prepare("UPDATE ml_seal_transfer_ledger AS l SET invalidated=1 WHERE invalidated=0 AND " + fence +
      " AND (EXISTS (SELECT 1 FROM ml_seal_transfer_effective e WHERE e.holder=l.holder AND e.kind=l.kind AND e.asset<>l.asset)" +
      " OR EXISTS (SELECT 1 FROM json_each(?) r WHERE json_extract(r.value,'$.owner')=l.holder AND json_extract(r.value,'$.kind')=l.kind))").bind(revision,digest,JSON.stringify(reserved)),
    db.prepare("UPDATE ml_seal_transfer_offers AS f SET state='cancelled',decided_at=? WHERE state='pending' AND " + fence +
      " AND NOT EXISTS (SELECT 1 FROM ml_seal_transfer_effective e WHERE e.asset=f.asset AND e.holder=f.sender AND e.sequence=f.sequence)")
      .bind(Date.now(),revision,digest)
  ]);
  head = await transferHead(db);
  if (head?.revision !== revision || head.digest !== digest) throw new Error("stale_catalogue");
  cache.proof = null;
  return catalogue;
}
async function transferProof(db, key, catalogue, fresh = false) {
  const cache = transferStateCache(db);
  if (!fresh && cache.proof && Date.now() - cache.proof.issued < 15_000 &&
      cache.proof.catalogue === catalogue.digest) return cache.proof;
  const [headResult, rowsResult] = await db.batch([
    db.prepare("SELECT revision,digest,version FROM ml_seal_transfer_head WHERE singleton=1"),
    db.prepare("SELECT origin,caption,holder,sequence,invalidated FROM ml_seal_transfer_ledger ORDER BY asset LIMIT 301")
  ]);
  const head = headResult.results[0], rows = rowsResult.results;
  if (!head || head.revision !== catalogue.revision || head.digest !== catalogue.digest || rows.length > transferMaxAssets)
    throw new Error("stale_catalogue");
  const issued = Date.now(), expires = issued + transferProofLifetime;
  const proof = { revision: head.revision, catalogue: head.digest, version: head.version, issued, expires, rows };
  const canonical = "materialless-seal-transfer-v1\n" +
    [proof.revision, proof.catalogue, proof.version, issued, expires].join("\n") + "\n" +
    rows.map(r => [r.origin, r.caption, r.holder, r.sequence, r.invalidated].join("|") + "\n").join("");
  proof.signature = transferRawToDer(new Uint8Array(await crypto.subtle.sign({ name:"ECDSA", hash:"SHA-256" }, key, new TextEncoder().encode(canonical))));
  cache.proof = proof;
  return proof;
}
async function transferRate(db, actor) {
  const minute = Math.floor(Date.now() / 60_000);
  return Boolean(await db.prepare("INSERT INTO ml_seal_transfer_rate(actor,minute,attempts) VALUES(?,?,1) " +
    "ON CONFLICT(actor) DO UPDATE SET minute=excluded.minute,attempts=CASE WHEN excluded.minute>ml_seal_transfer_rate.minute THEN 1 ELSE attempts+1 END " +
    "WHERE excluded.minute>ml_seal_transfer_rate.minute OR attempts<20 RETURNING actor").bind(actor,minute).first());
}
async function transferBody(request) {
  if (!request.body || Number(request.headers.get("content-length")) > 2048) return null;
  const reader = request.body.getReader(), decoder = new TextDecoder("utf-8", {fatal:true});
  let bytes = 0, text = "";
  try {
    while (true) {
      const {done,value} = await reader.read();
      if (done) return JSON.parse(text + decoder.decode());
      bytes += value.byteLength;
      if (bytes > 2048) return null;
      text += decoder.decode(value,{stream:true});
    }
  } catch { return null; }
  finally { await reader.cancel().catch(() => {}); }
}
async function sealTransfers(request, env, url) {
  const db = env.DB, path = url.pathname.substring("/v1/seals/transfers/".length), method = request.method;
  const key = await transferIssuer(env);
  if (!key) return json({error:"transfer_unavailable"},503);
  try {
    if (path === "proof" && method === "GET") {
      const cached = transferStateCache(db).proof;
      if (cached && Date.now() - cached.issued < 15_000)
        return Response.json(cached, { headers: {"Cache-Control":"no-store"} });
      const catalogue = await syncTransferCatalogue(db, false);
      return Response.json(await transferProof(db,key,catalogue), { headers: {"Cache-Control":"no-store"} });
    }
    if (!(path === "inbox" && method === "GET") && !(["offer","accept","decline","cancel"].includes(path) && method === "POST"))
      return json({error:"not_found"},404);
    const actor = Number(await userFromToken(request,env));
    if (!validUserId(actor)) return json({error:"unauthorized"},401);
    const sessionHash = await hash((request.headers.get("Authorization") || "").replace("Bearer ", ""));
    const linked = "EXISTS (SELECT 1 FROM sessions WHERE token_hash=? AND telegram_user_id=?)";
    if (!await transferRate(db,actor)) return json({error:"rate_limited"},429);
    const time = Date.now();
    const offerFields = "id,caption,sender,recipient,state,expires_at,created_at";
    const byId = id => db.prepare("SELECT " + offerFields + " FROM ml_seal_transfer_offers WHERE id=? AND (sender=? OR recipient=?)").bind(id,actor,actor).first();
    if (path === "inbox") {
      // Only the two authenticated participants see pending or rejected offers.
      const {results} = await db.prepare("SELECT " + offerFields +
        " FROM ml_seal_transfer_offers WHERE (sender=? OR recipient=?) ORDER BY CASE WHEN state='pending' AND expires_at>? THEN 0 ELSE 1 END,created_at DESC LIMIT 50").bind(actor,actor,time).all();
      return Response.json({offers:results.map(r => ({...r,state:r.state==="pending" && r.expires_at<=time?"expired":r.state}))},
        {headers:{"Cache-Control":"no-store"}});
    }
    const body = await transferBody(request);
    if (!body || Array.isArray(body) || typeof body !== "object" || typeof body.id !== "string" || !transferOfferId.test(body.id))
      return json({error:"bad_request"},400);
    if (path === "offer") {
      const recipient = body.recipient, seal = transferSeal(body.caption);
      if (Object.keys(body).length !== 3 || !validUserId(recipient) || recipient===actor || !seal)
        return json({error:"bad_recipient_or_seal"},400);
      // Idempotent request ID; changing recipient or caption under it is rejected.
      const existing = await byId(body.id);
      if (existing) return existing.sender===actor && existing.recipient===recipient && existing.caption===body.caption
        ? json({offer:existing}) : json({error:"offer_unavailable"},409);
      if (!await db.prepare("SELECT 1 FROM sessions WHERE telegram_user_id=? LIMIT 1").bind(recipient).first())
        return json({error:"recipient_unlinked"},409);
      const catalogue = await syncTransferCatalogue(db,true);
      if (catalogue.reserved.some(r=>r.owner===recipient && r.kind===seal.kind)) return json({error:"offer_unavailable"},409);
      const fence = "EXISTS (SELECT 1 FROM ml_seal_transfer_head WHERE singleton=1 AND revision=? AND digest=?)";
      await db.batch([
        db.prepare("UPDATE ml_seal_transfer_offers SET state='expired',decided_at=? WHERE state='pending' AND sender=? AND expires_at<=?").bind(time,actor,time),
        db.prepare("INSERT INTO ml_seal_transfer_offers(id,asset,caption,sender,sender_session,recipient,sequence,created_at,expires_at) " +
          "SELECT ?,e.asset,e.caption,?,?,?,e.sequence,?,? FROM ml_seal_transfer_effective e WHERE e.holder=? AND e.caption=? AND " + fence +
          " AND " + linked + " AND EXISTS (SELECT 1 FROM sessions WHERE telegram_user_id=?) " +
          " AND NOT EXISTS (SELECT 1 FROM ml_seal_transfer_effective owned WHERE owned.holder=? AND owned.kind=e.kind) " +
          " AND (SELECT COUNT(*) FROM ml_seal_transfer_offers WHERE recipient=? AND state='pending' AND expires_at>?)<20 " +
          " AND (SELECT COUNT(*) FROM ml_seal_transfer_offers)<10000 ON CONFLICT DO NOTHING")
          .bind(body.id,actor,sessionHash,recipient,time,time+transferOfferLifetime,actor,body.caption,catalogue.revision,catalogue.digest,sessionHash,actor,recipient,recipient,recipient,time)
      ]);
      const offer = await byId(body.id);
      if (!offer || offer.sender!==actor || offer.recipient!==recipient || offer.caption!==body.caption) return json({error:"offer_unavailable"},409);
      return json({offer});
    }
    if (Object.keys(body).length !== 1) return json({error:"bad_request"},400);
    let offer = await byId(body.id);
    if (!offer || (path === "cancel" ? offer.sender !== actor : offer.recipient !== actor)) return json({error:"not_found"},404);
    if (path === "decline" || path === "cancel") {
      const state = path === "decline" ? "declined" : "cancelled";
      await db.prepare("UPDATE ml_seal_transfer_offers SET state=?,decided_at=? WHERE id=? AND state='pending' AND " +
        (path === "decline" ? "recipient=?" : "sender=?") + " AND " + linked).bind(state,time,body.id,actor,sessionHash,actor).run();
      return json({offer:await byId(body.id)});
    }
    const catalogue = await syncTransferCatalogue(db,true);
    if (offer.state === "pending") {
      const seal = transferSeal(offer.caption);
      if (!seal || catalogue.reserved.some(r=>r.owner===actor && r.kind===seal.kind)) return json({error:"offer_unavailable"},409);
      // Recheck the actor session after fresh catalogue fetch; stale/revoked
      // sessions cannot finish an acceptance.
      if (Number(await userFromToken(request,env)) !== actor) return json({error:"unauthorized"},401);
      const decided = Date.now();
      try {
        await db.prepare("UPDATE ml_seal_transfer_offers SET state='accepted',decided_at=? WHERE id=? AND recipient=? AND state='pending' AND expires_at>? " +
          "AND EXISTS (SELECT 1 FROM ml_seal_transfer_head WHERE singleton=1 AND revision=? AND digest=?) AND " + linked)
          .bind(decided,body.id,actor,decided,catalogue.revision,catalogue.digest,sessionHash,actor).run();
      } catch (e) {
        if (String(e).includes("seal_transfer_unavailable") || String(e).includes("UNIQUE constraint")) return json({error:"offer_unavailable"},409);
        throw e;
      }
    }
    offer = await byId(body.id);
    if (offer?.state !== "accepted") return json({error:"offer_unavailable"},409);
    transferStateCache(db).proof = null;
    // A lost response is recoverable: the same accepted offer never moves the
    // asset twice, and returns a fresh signed authoritative snapshot.
    return json({offer,proof:await transferProof(db,key,catalogue,true)});
  } catch (e) {
    const failure = String(e);
    if (/catalogue|fetch failed|network|HTTP/.test(failure)) return json({error:"catalogue_unavailable"},503);
    throw e;
  }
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
      if (path.startsWith("/v1/seals/transfers/")) return await sealTransfers(request, env, url);
      if (path === "/v1/seals/showcases" || path === "/v1/seals/showcases/me") return await sealShowcases(request, env, url);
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

      if (path === "/v1/me/profile-design" && (method === "PUT" || method === "DELETE")) {
        const id = Number(await userFromToken(request, env));
        if (!validUserId(id)) return json({ error: "unauthorized" }, 401);
        if (method === "DELETE") {
          await env.DB.prepare("DELETE FROM ml_profile_designs WHERE telegram_user_id = ?").bind(id).run();
          return json({ ok: true, profile_design_version: 1 });
        }
        // No ID, image, free-form text, or unrecognized fields can be submitted.
        if (Number(request.headers.get("Content-Length")) > 1024) return json({ error: "invalid design" }, 400);
        let body;
        try {
          const reader = request.body?.getReader();
          if (!reader) return json({ error: "invalid design" }, 400);
          let size = 0, bytes = new Uint8Array(1024);
          for (;;) {
            const { done, value } = await reader.read();
            if (done) break;
            if (size + value.length > bytes.length) {
              await reader.cancel();
              return json({ error: "invalid design" }, 400);
            }
            bytes.set(value, size);
            size += value.length;
          }
          body = JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(bytes.subarray(0, size)));
        } catch { return json({ error: "invalid design" }, 400); }
        if (!validProfileDesign(body)) return json({ error: "invalid design" }, 400);
        await env.DB.prepare(
          "INSERT INTO ml_profile_designs (telegram_user_id, " + designFields.join(", ") + ") VALUES (?, ?, ?, ?, ?, ?, ?) " +
          "ON CONFLICT(telegram_user_id) DO UPDATE SET " + designFields.map(key => key + " = excluded." + key).join(", ")
        ).bind(id, ...designFields.map(key => body[key])).run();
        return json({ ok: true, profile_design_version: 1 });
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
        const id = Number(match[1]);
        if (!validUserId(id)) return json({ error: "not found" }, 404);
        const row = await env.DB.prepare(
          "SELECT p.profile_color_id, CAST(p.profile_emoji_id AS TEXT) AS profile_emoji_id, " +
          "p.show_premium_icon, p.updated_at, s.emoji_status_id, s.emoji_status_until, " +
          designFields.map(key => "d." + key).join(", ") + " " +
          "FROM (SELECT ? AS telegram_user_id) u LEFT JOIN profiles p ON p.telegram_user_id = u.telegram_user_id " +
          "LEFT JOIN profile_emoji_statuses s ON p.telegram_user_id = s.telegram_user_id " +
          "AND (s.emoji_status_until IS NULL OR s.emoji_status_until > ?) " +
          "LEFT JOIN ml_profile_designs d ON d.telegram_user_id = u.telegram_user_id " +
          "WHERE p.telegram_user_id IS NOT NULL OR d.telegram_user_id IS NOT NULL"
        ).bind(id, now()).first();
        return row ? Response.json(row, { headers: { "Cache-Control": "no-store" } }) : json({ error: "not found" }, 404);
      }

      return json({ error: "not found" }, 404);
    } catch (e) {
      console.error(e);
      return json({ error: "server error" }, 500);
    }
  },
};
