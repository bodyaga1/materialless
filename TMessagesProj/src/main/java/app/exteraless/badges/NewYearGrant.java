package app.exteraless.badges;

import org.json.JSONObject;

import java.time.LocalDate;

/** Campaign signatures cannot authorize any ordinary badge, another seal kind or a date outside this event. */
final class NewYearGrant {
    // Provision a distinct campaign public key here before release (SPKI, Base64).
    // An empty pin disables the feature and never trusts server responses.
    static final String ISSUER_PUBLIC_KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEskiOzKetxt7gmbs91qM/PiktsXClbER+cQTwytTkZdBRaX9AOL8zBld/GPQWBV3WGfammOYrBWu9B/Y3kCqVVA==";
    static final LocalDate FIRST_DAY = LocalDate.of(2026, 12, 31);
    static final LocalDate LAST_DAY = LocalDate.of(2027, 1, 14);
    final long owner;
    final SupporterBadge badge;
    final String signature;

    private NewYearGrant(long owner, SupporterBadge badge, String signature) {
        this.owner = owner;
        this.badge = badge;
        this.signature = signature;
    }

    static String message(long owner, int serial, LocalDate issued) {
        return "materialless-new-year-2027-v1\n" + owner + "\n" + serial + "\n" + issued;
    }

    static NewYearGrant verify(JSONObject row, String publicKey) {
        if (row == null || publicKey == null || publicKey.isEmpty()) return null;
        try {
            // Require integral JSON numbers; optLong/optInt would accept fractional values.
            if (!(row.get("telegram_user_id") instanceof Number) || !(row.get("serial") instanceof Number)) return null;
            long owner = Long.parseLong(row.get("telegram_user_id").toString());
            int serial = Integer.parseInt(row.get("serial").toString());
            String date = row.getString("issued_on");
            LocalDate issued = LocalDate.parse(date);
            String signature = row.getString("signature");
            if (owner <= 0 || owner >= (1L << 52) || serial < 2 || serial > 999999999
                    || !date.equals(issued.toString()) || issued.isBefore(FIRST_DAY) || issued.isAfter(LAST_DAY)
                    || signature.length() > 104 || !BadgesCrypto.verify(publicKey, message(owner, serial, issued), signature)) return null;
            return new NewYearGrant(owner, new SupporterBadge(SupporterBadge.Kind.TREE, serial, issued), signature);
        } catch (Exception ignored) {
            return null;
        }
    }

    JSONObject json() throws Exception {
        return new JSONObject().put("telegram_user_id", owner).put("serial", badge.number)
                .put("issued_on", badge.since.toString()).put("signature", signature);
    }
}
