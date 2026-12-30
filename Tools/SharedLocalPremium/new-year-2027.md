# New Year 2027 collectible campaign

The event is free and uses the existing Telegram-linked account/session. Each account can claim one numbered tree from **2026-12-31 00:00:00 UTC inclusive until 2027-01-15 00:00:00 UTC exclusive (January 14 inclusive)**. A claim is immutable and remains owned afterward. No usage telemetry is involved. Signed rows expose only Telegram account ID, serial, UTC issue date and signature; the client explains this visibility before linking.

## Release prerequisites (do not skip)

1. Fetch and **verify the fresh official signed badge catalogue**. The preflight on 2026-12-29 found exactly one pre-existing tree: #0001 belonging to 5714769221 (issued 2026-12-28). The included migration reserves this ID and serial; new serials start at #0002. If any additional legacy trees exist, **stop and adapt the reservations/check constraints before deployment**. Do not manually issue further tree serials from old client builds while this campaign is active. New builds with a campaign issuer configured disable ordinary manual tree numbers. The offline signing owner may manually issue the reserved, nontransferable #0000 to their own Telegram account only (not to an account already known to have a campaign tree). The campaign still allocates only #0002 and above; no change to #0001 or campaign signatures.
2. Generate a **separate P-256 campaign key**, not the offline catalogue owner's key. For example, in a protected temporary folder with `umask 077`, `openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:prime256v1 -out campaign.pem`. Export private PKCS#8 DER/Base64 directly to a protected secret provisioning flow; do not print it to chat/logs or commit it. The public SPKI can be exported using `openssl pkey -in campaign.pem -pubout -outform DER | base64 -w0`.
3. Configure the private Base64 PKCS#8 as the **Worker secret** `NEW_YEAR_ISSUER_PKCS8` on SharedLocalPremium (not the installs counter Worker). Pin only the matching public Base64 SPKI in `NewYearGrant.ISSUER_PUBLIC_KEY` before compiling the release. The empty development pin and absent/malformed server key fail closed; no ownership can be granted by an unsigned API response.
4. For a database without campaign tables, apply `new-year-2027.sql` once to the existing SharedLocalPremium D1 DB. It is idempotent. If the campaign tables already exist with the January 7 CHECK, follow the extension migration below instead. Deploy the new route implementation, preserving all other live Worker routes and bindings. Validate key correspondence before exposing claims, for example by signing and verifying a campaign test message locally with the generated pair (do not issue real production grants for testing).
5. Confirm public GET `/v1/seals/new-year?after=0` reports the UTC timestamps and a configured issuer; unauthenticated POST `/v1/seals/new-year/claim` with `{}` returns 401. Before the UTC event opens, an authenticated account other than the legacy holder receives `campaign_closed`. Test the event using isolated fixture DB/keys, not by bypassing production dates. The APK release must use the exact same public key as the deployed private key. Keep the dedicated secret protected for any legitimate interrupted allocation that needs recovery after the event. Never use it to sign an unrestricted badge catalogue.

## Extend an already installed campaign (January 7 → January 14)

Do **not** re-run the bootstrap to change an existing CHECK constraint: SQLite's
`CREATE TABLE IF NOT EXISTS` will leave the old date limit unchanged.

1. Before the Worker change, inspect `sqlite_schema` for the two campaign tables
   and verify the current schema matches the previous deployment (January 7 CHECK,
   publication FK to claims). Verify the existing keys/bindings are unchanged and
   the #0001 reservation exists. Take a D1 backup/export or Time Travel bookmark.
2. On an isolated database copy, use the same schema and migration and verify
   claims and publications, including pending unsigned allocations, exact serials,
   dates, cursor/signature pairs, and both `sqlite_sequence` high-water marks.
   Record these before/after checks for the production database as well. If the
   production schema or its data differs from expectations, stop; do not reset it.
3. Apply `new-year-migrations/0001_extend_to_january_14.sql` through D1's migration
   runner as **one atomic migration**. Set the temporary Wrangler configuration
   for the existing database binding's `migrations_dir` to this dedicated
   directory and apply with `wrangler d1 migrations apply <existing-db-name> --remote --config <config>`.
   Do not execute individual statements or add manual BEGIN/COMMIT. D1 owns
   the transaction. The new tables receive exact copies of all old data,
   then the old tables are replaced in FK-safe order; checks stay enabled.
   Verify the new CHECK ends on January 14, the original #0001 reservation,
   all row values, the original sequence marks, and empty
   `PRAGMA foreign_key_check` before advancing. Backups and all issued numbers
   must remain intact. A failed transactional migration rolls back; investigate
   any failure before proceeding.
4. Only after schema success, deploy the Worker with `newYearEnd` set to
   `2027-01-15T00:00:00Z`, preserving all existing bindings and the existing
   campaign signing secret. Verify GET reports the exact new deadline. Release
   the Android version with the extended deadline and the **same pinned key**.
   Old clients have an exact deadline check and a shorter signed-date acceptance
   window, so they require an update to claim/display the extended campaign.
   Do not issue dummy/live production claims or bypass dates to test the change.

## Integrity

An authenticated POST derives ownership from the existing bot session, never a body ID. The D1 UNIQUE account constraint and atomic allocation prevent duplicate owners or serials under concurrent requests. One-time P-256 signatures bind the exact account, serial and date to the literal domain `materialless-new-year-2027-v1`; Android accepts only tree serials >=2 and dates inside the campaign. It rejects unsigned or conflicting rows and never treats preferences as ownership. Existing offline catalogue signatures take precedence over a campaign serial collision. No campaign grant is written into the signed owner catalogue or used for ordinary badges.

Publishing a signature uses a separate auto-increment cursor. Interrupted allocation may be retried after closing and publish behind no cursor, without opening new claims. Public signed grants remain accessible after closing and even if the signer is unavailable, and the Android cache rechecks signatures before displaying offline ownership. Keep the two DB tables and published signatures indefinitely.

Run `node --test Tools/SharedLocalPremium/new-year-2027.test.mjs Tools/SharedLocalPremium/shared-features.test.mjs` for concurrent retries, expiry edges, signatures, legacy reservations and unrelated route regressions. Use the Android badge test suite and compile the final pinned candidate before publication.
