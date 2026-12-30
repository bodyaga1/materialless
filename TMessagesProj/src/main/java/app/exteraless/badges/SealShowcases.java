package app.exteraless.badges;

import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserConfig;
import app.exteraless.premium.SharedLocalPremium;
import app.exteraless.features.BuiltInFeatures;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Ordered, account-authenticated public presentation, separate from equipped seals and ownership. */
final class SealShowcases {
    static final int COLUMNS = 4;
    private static volatile Map<Long, Choice> choices;
    private static volatile boolean supported;
    private static long checkedAt = -1;
    private static boolean loading;
    private static long revision;
    private static final long REFRESH_MS = 5 * 60_000L;

    record Choice(int rows, List<SupporterBadge> captions, boolean hidden, boolean orbit) {}

    static boolean ready() { return choices != null; }
    static boolean editable() { return ready() && supported; }

    static Choice effectiveChoice(long owner, List<SupporterBadge> owned) {
        return !supported && BuiltInFeatures.compactSealShowcase() ? new Choice(1, owned, false, false) : choice(owner);
    }

    static Choice choice(long owner) {
        Map<Long, Choice> current = choices;
        return current == null ? null : current.get(owner);
    }

    static List<SupporterBadge> visible(List<SupporterBadge> owned, Choice choice) {
        return choice != null && choice.hidden() ? Collections.emptyList() : selectedOwned(owned, choice);
    }

    /** The editor can restore hidden selections without republishing a different order. */
    static List<SupporterBadge> selectedOwned(List<SupporterBadge> owned, Choice choice) {
        if (choice == null) return List.copyOf(owned.subList(0, Math.min(owned.size(), COLUMNS * 2)));
        ArrayList<SupporterBadge> result = new ArrayList<>();
        for (SupporterBadge badge : choice.captions()) {
            int index = owned.indexOf(badge);
            if (index >= 0 && !result.contains(badge)) result.add(owned.get(index));
            if (result.size() == choice.rows() * COLUMNS) break;
        }
        return List.copyOf(result);
    }

    private static Choice parse(JSONObject value) {
        if (value == null) return null;
        int rows = value.optInt("rows", 0);
        JSONArray array = value.optJSONArray("captions");
        if ((rows != 1 && rows != 2) || array == null || array.length() > rows * COLUMNS) return null;
        ArrayList<SupporterBadge> parsed = new ArrayList<>();
        EnumSet<SupporterBadge.Kind> kinds = EnumSet.noneOf(SupporterBadge.Kind.class);
        for (int i = 0; i < array.length(); ++i) {
            SupporterBadge badge = SupporterBadge.parse(0, array.optString(i));
            if (badge == null || !kinds.add(badge.kind)) return null;
            parsed.add(badge);
        }
        Object hidden = value.opt("hidden"), orbit = value.opt("orbit");
        if (hidden != null && !(hidden instanceof Boolean) || orbit != null && !(orbit instanceof Boolean)) return null;
        return new Choice(rows, List.copyOf(parsed), Boolean.TRUE.equals(hidden), Boolean.TRUE.equals(orbit));
    }

    static void refresh() { refresh(false); }

    static void refresh(boolean force) {
        AndroidUtilities.runOnUIThread(() -> {
            long now = SystemClock.elapsedRealtime();
            if (loading || !force && checkedAt >= 0 && now - checkedAt < REFRESH_MS) return;
            loading = true;
            checkedAt = now;
            fetch(0, 0, new HashMap<>(), revision);
        });
    }

    private static void fetch(long after, int page, HashMap<Long, Choice> next, long startedRevision) {
        if (page >= 500) { loading = false; return; }
        SharedLocalPremium.requestSealShowcases(UserConfig.selectedAccount, after, (data, error) -> {
            if (revision != startedRevision) {
                loading = false;
                refresh(true);
                return;
            }
            if (data == null) {
                loading = false;
                // Old services have no showcase endpoint. Only an explicit 404,
                // never a network or server error, activates legacy defaults.
                if (page == 0 && choices == null && "not_found".equals(error)) {
                    choices = Collections.emptyMap();
                    BadgesRepository.INSTANCE.presentationChanged();
                }
                return;
            }
            JSONArray items = data.optJSONArray("showcases");
            if (items == null || items.length() > 60) { loading = false; return; }
            long last = after;
            for (int i = 0; i < items.length(); i++) {
                JSONObject row = items.optJSONObject(i);
                long id = row == null ? 0 : row.optLong("telegram_user_id");
                Choice choice = parse(row);
                if (!BadgesRepository.validClientUserId(id) || id <= last || choice == null) {
                    loading = false;
                    return;
                }
                last = id;
                next.put(id, choice);
            }
            long cursor = data.optLong("after", 0);
            if (cursor != 0) {
                if (cursor != last || cursor <= after) { loading = false; return; }
                fetch(cursor, page + 1, next, startedRevision);
                return;
            }
            loading = false;
            if (!supported || !next.equals(choices)) {
                supported = true;
                choices = Collections.unmodifiableMap(next);
                BadgesRepository.INSTANCE.presentationChanged();
            }
        });
    }

    static void select(int account, long owner, int rows, List<SupporterBadge> selection, boolean hidden, boolean orbit, SharedLocalPremium.GiftResult result) {
        if (!editable()) { result.done(null, "unavailable"); return; }
        if (!BadgesRepository.INSTANCE.transferOwnershipReady()) { result.done(null, "ownership_pending"); return; }
        List<SupporterBadge> selected = List.copyOf(selection);
        EnumSet<SupporterBadge.Kind> kinds = EnumSet.noneOf(SupporterBadge.Kind.class);
        if (UserConfig.getInstance(account).getClientUserId() != owner || rows < 1 || rows > 2
                || selected.size() > rows * COLUMNS || !BadgesRepository.INSTANCE.collectionOf(owner).containsAll(selected)) {
            result.done(null, "not_owner");
            return;
        }
        try {
            JSONArray array = new JSONArray();
            for (SupporterBadge badge : selected) {
                if (!kinds.add(badge.kind)) { result.done(null, "bad_showcase"); return; }
                array.put(badge.caption());
            }
            JSONObject body = new JSONObject().put("rows", rows).put("captions", array).put("hidden", hidden).put("orbit", orbit);
            SharedLocalPremium.selectSealShowcase(account, body, (data, error) -> {
                Choice confirmed = parse(data);
                if (data == null || !data.optBoolean("ok") || !(data.opt("hidden") instanceof Boolean) || !(data.opt("orbit") instanceof Boolean)
                        || !new Choice(rows, selected, hidden, orbit).equals(confirmed)) {
                    result.done(null, error);
                    return;
                }
                if (UserConfig.getInstance(account).getClientUserId() != owner) {
                    result.done(null, "not_owner");
                    return;
                }
                revision++;
                HashMap<Long, Choice> next = new HashMap<>(choices);
                next.put(owner, confirmed);
                choices = Collections.unmodifiableMap(next);
                checkedAt = -1;
                BadgesRepository.INSTANCE.presentationChanged();
                refresh();
                result.done(data, null);
            });
        } catch (Exception e) {
            result.done(null, "bad_showcase");
        }
    }

    private SealShowcases() {}
}
