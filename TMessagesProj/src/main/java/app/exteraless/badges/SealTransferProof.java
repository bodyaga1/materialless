package app.exteraless.badges;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/** A signed complete transfer overlay, anchored to an exact owner-catalogue revision. */
final class SealTransferProof {
    // Separate P-256 SPKI pin. Leave blank until the distinct Worker issuer has
    // been provisioned and the old-client compatibility limitation accepted.
    static final String ISSUER_PUBLIC_KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEG+C9M6U1IYPfzoxyC9mCEReSY4113e/QA3aGk41HS4BumUWKK6HJ+agMGYK3aEXn3uK8pGrFBCCKltD1IIKZpw==";
    static final long MAX_VALIDITY_MS = 90_000;
    final long revision, version, issued, expires;
    final String catalogue;
    private final Map<String, Row> rows;

    private static final class Row {
        final long holder, sequence;
        final boolean invalidated;
        Row(long holder, long sequence, boolean invalidated) {
            this.holder = holder;
            this.sequence = sequence;
            this.invalidated = invalidated;
        }
    }

    private SealTransferProof(long revision, String catalogue, long version, long issued, long expires, Map<String, Row> rows) {
        this.revision = revision;
        this.catalogue = catalogue;
        this.version = version;
        this.issued = issued;
        this.expires = expires;
        this.rows = Collections.unmodifiableMap(rows);
    }

    /** A version may be re-signed with a new lease, but its actual state is immutable. */
    boolean sameState(SealTransferProof other) {
        if (other == null || revision != other.revision || version != other.version
                || !catalogue.equals(other.catalogue) || rows.size() != other.rows.size()) return false;
        for (Map.Entry<String, Row> entry : rows.entrySet()) {
            Row a = entry.getValue(), b = other.rows.get(entry.getKey());
            if (b == null || a.holder != b.holder || a.sequence != b.sequence || a.invalidated != b.invalidated) return false;
        }
        return true;
    }

    static boolean transferable(SupporterBadge.Kind kind) {
        return kind == SupporterBadge.Kind.ORBIT || kind != null && kind.isGuitar();
    }

    static boolean transferable(SupporterBadge seal) {
        return seal != null && seal.number > 0 && transferable(seal.kind);
    }

    static boolean configured() {
        return !ISSUER_PUBLIC_KEY.isEmpty() && !ISSUER_PUBLIC_KEY.equals(BadgesConfig.OWNER_PUBLIC_KEY)
                && !ISSUER_PUBLIC_KEY.equals(NewYearGrant.ISSUER_PUBLIC_KEY);
    }

    private static long integral(JSONObject data, String field) throws Exception {
        Object raw = data.get(field);
        if (!(raw instanceof Number)) throw new IllegalArgumentException();
        return Long.parseLong(raw.toString());
    }

    /** -1 means the owner withdrew the canonical origin or the overlay is tombstoned. */
    long holder(long origin, SupporterBadge badge) {
        if (!transferable(badge)) return -1;
        Row row = rows.get(origin + "|" + badge.caption());
        return row == null ? origin : row.invalidated ? -1 : row.holder;
    }

    static SealTransferProof verify(JSONObject data, String pin, long now) {
        if (data == null || pin == null || pin.isEmpty() || pin.equals(BadgesConfig.OWNER_PUBLIC_KEY)
                || pin.equals(NewYearGrant.ISSUER_PUBLIC_KEY)) return null;
        try {
            long revision = integral(data, "revision"), version = integral(data, "version");
            long issued = integral(data, "issued"), expires = integral(data, "expires");
            String catalogue = data.getString("catalogue"), signature = data.getString("signature");
            JSONArray records = data.getJSONArray("rows");
            if (revision <= 0 || version <= 0 || !catalogue.matches("[0-9a-f]{64}")
                    || issued <= 0 || issued > now + 30_000 || expires <= now || expires <= issued
                    || expires - issued > MAX_VALIDITY_MS || signature.length() > 104 || records.length() > 300) return null;
            StringBuilder message = new StringBuilder("materialless-seal-transfer-v1\n")
                    .append(revision).append('\n').append(catalogue).append('\n').append(version).append('\n')
                    .append(issued).append('\n').append(expires).append('\n');
            HashMap<String, Row> rows = new HashMap<>();
            HashSet<String> activeSerials = new HashSet<>(), activeSlots = new HashSet<>();
            String last = "";
            for (int i = 0; i < records.length(); i++) {
                JSONObject record = records.getJSONObject(i);
                long origin = integral(record, "origin"), holder = integral(record, "holder");
                long sequence = integral(record, "sequence"), invalidated = integral(record, "invalidated");
                String caption = record.getString("caption");
                SupporterBadge seal = SupporterBadge.parse(0, caption);
                if (!BadgesRepository.validClientUserId(origin) || !BadgesRepository.validClientUserId(holder)
                        || sequence <= 0 || invalidated < 0 || invalidated > 1 || !transferable(seal)) return null;
                String asset = origin + "|" + caption;
                if (asset.compareTo(last) <= 0) return null;
                last = asset;
                if (invalidated == 0 && (!activeSerials.add(seal.kind + "|" + seal.number)
                        || !activeSlots.add(holder + "|" + seal.kind))) return null;
                rows.put(asset, new Row(holder, sequence, invalidated != 0));
                message.append(origin).append('|').append(caption).append('|').append(holder).append('|')
                        .append(sequence).append('|').append(invalidated).append('\n');
            }
            if (!BadgesCrypto.verify(pin, message.toString(), signature)) return null;
            return new SealTransferProof(revision, catalogue, version, issued, expires, rows);
        } catch (Exception ignored) {
            return null;
        }
    }
}
