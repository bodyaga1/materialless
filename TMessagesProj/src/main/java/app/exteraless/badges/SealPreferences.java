package app.exteraless.badges;

import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserConfig;

import app.exteraless.premium.SharedLocalPremium;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.HashMap;
import java.util.Collections;
import java.util.Map;

/** An authenticated public choice, never an ownership grant. Only an exact signed caption may be worn. */
final class SealPreferences {
    private static volatile Map<Long, SupporterBadge> choices = Collections.emptyMap();
    private static volatile Map<Long, List<SupporterBadge>> profileChoices = Collections.emptyMap();
    private static long checkedAt = -1;
    private static boolean loading;
    private static long revision;
    private static int pages;
    private static final long REFRESH_MS = 5 * 60_000L;

    static SupporterBadge preferred(long owner) {
        return choices.get(owner);
    }

    static List<SupporterBadge> visibleProfile(long owner) {
        return profileChoices.get(owner); // null = default selection; empty = only the main seal
    }

    private static List<SupporterBadge> parseProfile(JSONArray array) {
        if (array == null || array.length() > BadgesRepository.MAX_PROFILE_SEALS) return null;
        ArrayList<SupporterBadge> parsed = new ArrayList<>();
        EnumSet<SupporterBadge.Kind> kinds = EnumSet.noneOf(SupporterBadge.Kind.class);
        for (int i = 0; i < array.length(); i++) {
            SupporterBadge badge = SupporterBadge.parse(0, array.optString(i));
            if (badge == null || !kinds.add(badge.kind)) return null;
            parsed.add(badge);
        }
        return Collections.unmodifiableList(parsed);
    }

    static void refresh() { refresh(false); }

    static void refresh(boolean force) {
        AndroidUtilities.runOnUIThread(() -> {
            long now = SystemClock.elapsedRealtime();
            if (loading || !force && checkedAt >= 0 && now - checkedAt < REFRESH_MS) return;
            loading = true;
            pages = 0;
            checkedAt = now;
            fetch(0, new HashMap<>(), new HashMap<>(), revision);
        });
    }

    private static void fetch(long after, HashMap<Long, SupporterBadge> next, HashMap<Long, List<SupporterBadge>> profiles, long startedRevision) {
        if (++pages > 200) { loading = false; return; }
        SharedLocalPremium.requestSealPreferences(UserConfig.selectedAccount, after, (data, error) -> {
            if (data == null || revision != startedRevision) {
                loading = false;
                return;
            }
            JSONArray rows = data.optJSONArray("preferences");
            if (rows == null || rows.length() > 150) {
                loading = false;
                return;
            }
            long last = after;
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                long id = row == null ? 0 : row.optLong("telegram_user_id");
                SupporterBadge choice = row == null ? null : SupporterBadge.parse(0, row.optString("caption"));
                if (!BadgesRepository.validClientUserId(id) || id <= last) {
                    loading = false;
                    return;
                }
                last = id;
                if (choice != null) next.put(id, choice);
                List<SupporterBadge> selected = parseProfile(row.optJSONArray("profile"));
                if (selected != null) profiles.put(id, selected);
            }
            long cursor = data.optLong("after", 0);
            if (cursor != 0) {
                if (cursor != last || cursor <= after || next.size() >= 30_000) {
                    loading = false;
                    return;
                }
                fetch(cursor, next, profiles, startedRevision);
                return;
            }
            loading = false;
            if (!next.equals(choices) || !profiles.equals(profileChoices)) {
                choices = Collections.unmodifiableMap(next);
                profileChoices = Collections.unmodifiableMap(profiles);
                BadgesRepository.INSTANCE.presentationChanged();
            }
        });
    }

    static void selectProfile(int account, long owner, List<SupporterBadge> selected, SharedLocalPremium.GiftResult result) {
        List<SupporterBadge> collection = BadgesRepository.INSTANCE.collectionOf(owner);
        if (!BadgesRepository.INSTANCE.transferOwnershipReady()) { result.done(null, "ownership_pending"); return; }
        if (UserConfig.getInstance(account).getClientUserId() != owner || selected.size() > BadgesRepository.MAX_PROFILE_SEALS
                || !collection.containsAll(selected) || new java.util.HashSet<>(selected).size() != selected.size()) {
            result.done(null, "not_owner");
            return;
        }
        try {
            JSONArray array = new JSONArray();
            for (SupporterBadge badge : selected) array.put(badge.caption());
            JSONObject body = new JSONObject().put("profile", array);
            SharedLocalPremium.selectSeal(account, body, (data, error) -> {
                List<SupporterBadge> confirmed = data == null ? null : parseProfile(data.optJSONArray("profile"));
                if (data == null || !data.optBoolean("ok") || !selected.equals(confirmed)) {
                    result.done(null, error);
                    return;
                }
                if (UserConfig.getInstance(account).getClientUserId() != owner
                        || !BadgesRepository.INSTANCE.collectionOf(owner).containsAll(selected)) {
                    result.done(null, "not_owner");
                    return;
                }
                revision++;
                HashMap<Long, List<SupporterBadge>> next = new HashMap<>(profileChoices);
                next.put(owner, confirmed);
                profileChoices = Collections.unmodifiableMap(next);
                checkedAt = -1;
                BadgesRepository.INSTANCE.presentationChanged();
                refresh();
                result.done(data, null);
            });
        } catch (Exception e) {
            result.done(null, "bad_profile");
        }
    }

    static void select(int account, long owner, SupporterBadge badge, SharedLocalPremium.GiftResult result) {
        if (!BadgesRepository.INSTANCE.transferOwnershipReady()) { result.done(null, "ownership_pending"); return; }
        if (UserConfig.getInstance(account).getClientUserId() != owner ||
                !badge.equals(BadgesRepository.INSTANCE.collectibleOf(owner, badge.kind.displayId))) {
            result.done(null, "not_owner");
            return;
        }
        try {
            JSONObject body = new JSONObject().put("caption", badge.caption());
            SharedLocalPremium.selectSeal(account, body, (data, error) -> {
                if (data == null || !data.optBoolean("ok") || !badge.caption().equals(data.optString("caption"))) {
                    result.done(null, error);
                    return;
                }
                if (UserConfig.getInstance(account).getClientUserId() != owner ||
                        !badge.equals(BadgesRepository.INSTANCE.collectibleOf(owner, badge.kind.displayId))) {
                    result.done(null, "not_owner");
                    return;
                }
                revision++;
                HashMap<Long, SupporterBadge> next = new HashMap<>(choices);
                next.put(owner, badge);
                choices = Collections.unmodifiableMap(next);
                checkedAt = -1;
                BadgesRepository.INSTANCE.presentationChanged();
                refresh();
                result.done(data, null);
            });
        } catch (Exception e) {
            result.done(null, "bad_caption");
        }
    }
}
