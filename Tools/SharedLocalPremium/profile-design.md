# Shared profile design (v1)

Independent of Local Premium and seal ownership. The authenticated owner must explicitly opt in from Settings → materialless → Appearance → Share profile design. The existing bot session is reused if available; otherwise the disclosure explicitly approves a single service-bot linking command. Opt-out removes the public row; local design remains saved. Unknown servers return 404 on writes: the app shows that synchronization is not confirmed, while ordinary local appearance still works.

## Deployment order

1. Apply `profile-design.sql` to the **existing SharedLocalPremium D1 database** bound as `DB` by the worker (idempotent migration, no changes to older `profiles`, `sessions`, retired visual-decoration or seal tables). The existing `emoji-status.sql` migration is a prerequisite already used by the current Worker.
2. Deploy updated `worker.js` to the existing SharedLocalPremium service with all current routes/bindings/secrets unchanged. Deploy database migration **before** worker because `/v1/profiles/{id}` now joins `ml_profile_designs`. Never create a new worker or change service credentials for this feature.
3. For an explicitly consenting test account, verify PUT/GET/DELETE, existing appearance/reactions/seal functionality, second-account viewing and existing Local Premium removal. Do not copy test fixtures or tokens to production.

## API

`PUT /v1/me/profile-design` uses the session's Telegram owner ID, never a caller-provided ID. The body must contain exactly six numeric presentation fields:

- `design_style`: the validated current Profile Studio packed style (including all eight cover layers, accent and avatar position).
- `design_shape`: stable selectable avatar contour ID.
- `design_frame`: validated avatar frame style, width and palette/custom color.
- `design_crop`: validated draw-time zoom and pan; no photo is uploaded.
- `design_palette`: 0/1 avatar-derived palette selection.
- `design_hide_star`: 0/1 Premium star visibility preference; it neither changes Telegram Premium entitlement nor removes genuine server emoji statuses.

`DELETE /v1/me/profile-design` removes only the authenticated owner's presentation row. Both return `{ "ok": true, "profile_design_version": 1 }` only after successful DB mutation. The Android client then reads the same unauthenticated public GET used by another account. Publication remains pending unless the decoded design exactly matches the reviewed snapshot; removal remains pending unless the public row is absent or all six design columns are explicitly null. A failed public read never invalidates the authenticated gift session. The Settings row distinguishes rejected, unsupported, blocked, network and mismatched responses and permits an explicit retry. `GET /v1/profiles/{id}` gains these six nullable columns; existing Local Premium appearance fields remain unchanged. The design is intentionally public to clients that know the user's ID; it contains no messages, photos, private device settings, other-peer customization or Telegram authorization data. No enumeration endpoint is provided.

Clients before this feature ignore the new fields. New clients disable shared rendering when the row is absent or invalid; positive appearance records have a five-minute validity window; misses retry after ten seconds. Entering a profile explicitly revalidates the record, including after switching accounts. Temporary failures keep only an unexpired prior confirmation without extending its expiry; a confirmed absence clears it immediately. An explicitly enabled public avatar-derived palette is a fallback when no native or separately consented shared profile color exists; it never replaces the owner's existing gold/native profile color or theme accent, and never derives from a viewer-assigned personal photo. A viewer's own palette toggle does not recolor a foreign profile. Local Premium's separate profile color/background emoji remain subject to its own publication consent. Other Telegram clients cannot display this materialless-specific metadata. Existing local per-peer overrides take precedence over a remote user's shared style/shape/frame.

The retired materialless visual-decoration endpoints and bot administration are no longer in the Worker. Updating the Worker needs no D1 migration; do not drop historical tables or change seal ownership, profile data or sessions. The native Telegram gifts are unaffected.
