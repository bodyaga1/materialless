# materialless — opt-in active installations

Independent Cloudflare Worker + D1 service. The official materialless publication workflow uses the deployed public origin `https://materialless-active-installs.bonanalama.workers.dev`; local and fork builds default to no endpoint. The app must leave telemetry off until a user explicitly agrees. It must not send anything to a placeholder/unconfigured URL and must stop sending when consent is revoked.

## What is counted

These are consenting **installations**, not unique people or Telegram accounts. A random 256-bit installation secret is created locally after consent (64 lowercase hex characters); do not derive it from a device/account ID or synchronise it across devices. The app sends its version and secret when using the app, at most approximately once per 24 hours, with local retries on transient failures. The optional Retry-After or failure handling must not interrupt Telegram features.

The API hashes the secret with SHA-256 before storing it; the original secret is not persisted on the server. It retains only the hash, client version and server UTC activity time/day. Distinct hashes seen in the last rolling 24 hours, 7 days and 30 days are counted. The daily chart assigns each consenting installation to its last reported version for the UTC day. Statistics start from the deployment and consent, not from historical downloads.

When a user revokes consent, call the deletion endpoint with their existing secret, then discard it after acknowledgement. No further heartbeat is allowed; if they explicitly grant consent again, generate a fresh secret. A deletion request can be retried if the network is down. The server deletes both active and daily records atomically and keeps only a hashed revocation marker for 35 days to reject late/in-flight requests. Public cached totals can remain stale for up to five minutes. A scheduled cleanup expires old rows after approximately 35 days and revocation markers at expiration. Provider backup/retention policies may separately affect physical backup deletion.

No Telegram ID, phone number, chat/message contents, device model, advertising identifier, persistent IP address or User-Agent is collected or stored by the application code. Worker observability logs and traces are disabled in configuration. Cloudflare necessarily handles network requests and may process network information under its own infrastructure/privacy policies; do not describe the system as anonymous or claim no IP is ever processed. No third-party analytics SDK is needed.

## Deploy in your own Cloudflare account (manual)

1. Install Node.js 24+ and sign in to a Cloudflare account authorized to own the worker/DB. Start on its free plan; do not enable paid features implicitly.
2. Run from this directory:

   ```sh
   npx wrangler login
   npx wrangler d1 create materialless-active-installs
   ```

3. In `wrangler.toml`, replace `REPLACE_WITH_YOUR_DATABASE_UUID` with the returned D1 database ID. If you have multiple Cloudflare accounts, choose the intended one in Wrangler or set `CLOUDFLARE_ACCOUNT_ID` in your local shell. Never put API tokens in source. Create the tables:

   ```sh
   npx wrangler d1 migrations apply materialless-active-installs --remote
   npx wrangler secret put ADMIN_TOKEN
   npx wrangler deploy
   ```

   Use a new unpredictable administrator secret of at least 32 characters (for example, generate privately using `openssl rand -hex 32` and paste it at the secret prompt). The Worker fails closed without a suitable secret. Verify that Workers observability/logs/traces remain disabled in the deployed settings.

4. Wrangler prints the HTTPS address of the Worker; use that origin (without a path or trailing slash) as the Android client's build-time active-installs endpoint setting. This URL is public, not a secret. Do not put `ADMIN_TOKEN` in the app, in a link, in a public repo, or in build artifacts. Confirm the deployment from a browser via `/v1/counts` and the private admin page `/admin`.
5. Test opt in, automatic activity, consent withdrawal, disabled tracking after restart, and explicit re-consent with a fresh installation secret on a device before shipping an enabled production endpoint. Production metrics and consent UI must disclose that only participating installations are counted.

## API

All requests require HTTPS and no query string. JSON POSTs require `Content-Type: application/json` (optional UTF-8 charset), a body of at most 512 bytes, and exact fields.

| Endpoint | Request | Success |
|---|---|---|
| POST /v1/heartbeat | `{"id":"<64 lowercase hex>","version":"1.9.4-beta.7"}` | `{"ok":true}` |
| POST /v1/forget | `{"id":"<64 lowercase hex>"}` | `{"ok":true}` (idempotent) |
| GET /v1/counts | none | `{"active24h":0,"active7d":0,"active30d":0,"asOf":1760000000000}` |
| GET /v1/admin | `Authorization: Bearer <secret>` | totals plus `daily:[{"day":20600,"version":"1.9.4-beta.7","count":1}]` and `versions:[{"version":"1.9.4-beta.7","count":1}]` |
| GET /admin | none (no data without key) | Private-data dashboard shell; token input sends Authorization header only. |

`day` is the integer epoch UTC day; `asOf` is server epoch milliseconds. Other statuses: invalid request 400, invalid administrator key 401, unknown endpoint 404, wrong method 405, late heartbeat for revoked secret 410, transient error 503. Admin and POST responses are never cached. Public totals are cached for 300 seconds per Cloudflare edge location. Admin dashboard never stores the token in browser storage, URLs or cookies; it is only kept in the current page input while open. Click **Очистить** when finished.

## Limits

These are approximate counts; users can decline, be offline, clear their app data, or reinstall. Since the app is open source and the endpoint public, a malicious caller can fabricate fresh installation secrets. Random secrets and deduplication do not authenticate a device or provide anti-fraud attestations. Heartbeats for each ID suppress same-version row updates within one hour; public totals use a 5-minute cache. This is not a guaranteed protection against traffic spikes or synthetic identities. Review the current Cloudflare quotas and, if needed, configure modest edge request-rate or abuse limits at the provider level without creating application-level persistent IP logs. Consider the impact on shared NAT/VPN connections; never silently charge for quota overruns. The app should fail silently when statistics are unavailable.

Run the dependency-free local test suite:

```sh
node --test worker.test.mjs
```

The tests execute the actual SQL on SQLite via a D1-compatible adapter, including deduplication, deletion, transaction ordering, expiry, auth, cache and malformed requests. They do not prove behavior on deployed D1 or a physical Android device.
