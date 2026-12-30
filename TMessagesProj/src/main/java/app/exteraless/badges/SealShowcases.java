package app.exteraless.badges;

import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserConfig;
import app.exteraless.premium.SharedLocalPremium;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Ordered, account-authenticated public presentation, separate from equipped seals and ownership. */
final class SealShowcases {
    static final int COLUMNS = 4;
    enum State { IDLE, LOADING, READY, FAILED }
    private static volatile Map<Long, Choice> choices;
    private static volatile State state = State.IDLE;
    private static final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    private static long nextCheck;
    private static Read active;
    private static final long REFRESH_MS = 5 * 60_000L, RETRY_MS = 60_000L, READ_TIMEOUT_MS = 45_000L;

    /** Null orbit captions mean legacy fallback; an empty list is an explicit empty orbit. */
    record Choice(int rows, List<SupporterBadge> captions, boolean hidden, boolean orbit, List<SupporterBadge> orbitCaptions) {}

    private static final class Read {
        final int account = UserConfig.selectedAccount;
        final HashMap<Long, Choice> choices = new HashMap<>();
        final Runnable timeout = () -> fail(this);
    }

    static boolean ready() { return choices != null; }
    static boolean editable() { return ready(); }
    static State state() { return state; }
    static void addListener(Runnable listener) { listeners.addIfAbsent(listener); }
    static void removeListener(Runnable listener) { listeners.remove(listener); }
    private static void setState(State value) {
        if (state == value) return;
        state = value;
        for (Runnable listener : listeners) listener.run();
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

    /** Independent of visibility and row limit; an absent selection keeps legacy behavior. */
    static List<SupporterBadge> orbitSelectedOwned(List<SupporterBadge> owned, Choice choice) {
        if (choice == null || choice.orbitCaptions() == null) return selectedOwned(owned, choice);
        return selectedOwned(owned, new Choice(2, choice.orbitCaptions(), false, false, null));
    }

    private static List<SupporterBadge> parseCaptions(JSONArray array, int limit) {
        if (array == null || array.length() > limit) return null;
        ArrayList<SupporterBadge> parsed = new ArrayList<>();
        EnumSet<SupporterBadge.Kind> kinds = EnumSet.noneOf(SupporterBadge.Kind.class);
        for (int i = 0; i < array.length(); ++i) {
            SupporterBadge badge = SupporterBadge.parse(0, array.optString(i));
            if (badge == null || !kinds.add(badge.kind)) return null;
            parsed.add(badge);
        }
        return List.copyOf(parsed);
    }

    private static Choice parse(JSONObject value) {
        if (value == null) return null;
        int rows = value.optInt("rows", 0);
        if (rows != 1 && rows != 2) return null;
        List<SupporterBadge> captions = parseCaptions(value.optJSONArray("captions"), rows * COLUMNS);
        if (captions == null) return null;
        List<SupporterBadge> orbitCaptions = null;
        if (value.has("orbit_captions")) {
            orbitCaptions = parseCaptions(value.optJSONArray("orbit_captions"), COLUMNS * 2);
            if (orbitCaptions == null) return null;
        }
        Object hidden = value.opt("hidden"), orbit = value.opt("orbit");
        if (hidden != null && !(hidden instanceof Boolean) || orbit != null && !(orbit instanceof Boolean)) return null;
        return new Choice(rows, captions, Boolean.TRUE.equals(hidden), Boolean.TRUE.equals(orbit), orbitCaptions);
    }

    static void refresh() { refresh(false); }

    static void refresh(boolean force) {
        AndroidUtilities.runOnUIThread(() -> {
            long now = SystemClock.elapsedRealtime();
            if (active != null || !force && now < nextCheck) return;
            Read read = new Read();
            active = read;
            AndroidUtilities.runOnUIThread(read.timeout, READ_TIMEOUT_MS);
            setState(State.LOADING);
            fetch(read, 0, 0);
        });
    }

    /** Abandon only this attempt; stale responses may never overwrite a later save/read. */
    private static boolean finish(Read read) {
        if (active != read) return false;
        active = null;
        AndroidUtilities.cancelRunOnUIThread(read.timeout);
        return true;
    }

    private static void fail(Read read) {
        if (!finish(read)) return;
        nextCheck = SystemClock.elapsedRealtime() + RETRY_MS;
        // Never reinterpret a missing/blocked endpoint as an empty public table:
        // that would disclose hidden showcases. Keep the last complete snapshot.
        setState(State.FAILED);
    }

    private static void fetch(Read read, long after, int page) {
        if (active != read) return;
        if (page >= 500) { fail(read); return; }
        SharedLocalPremium.requestSealShowcases(read.account, after, (data, error) -> {
            if (active != read) return;
            if (data == null) { fail(read); return; }
            JSONArray items = data.optJSONArray("showcases");
            if (items == null || items.length() > 60 || !data.has("after")) { fail(read); return; }
            long last = after;
            for (int i = 0; i < items.length(); i++) {
                JSONObject row = items.optJSONObject(i);
                Object rawId = row == null ? null : row.opt("telegram_user_id");
                long id = rawId instanceof Number ? ((Number) rawId).longValue() : 0;
                Choice choice = parse(row);
                if (!(rawId instanceof Number) || ((Number) rawId).doubleValue() != id
                        || !BadgesRepository.validClientUserId(id) || id <= last || choice == null) {
                    fail(read);
                    return;
                }
                last = id;
                read.choices.put(id, choice);
            }
            // A missing/non-numeric cursor is not a last page; accept only the
            // server's explicit null terminator or its strictly advancing cursor.
            if (!data.isNull("after")) {
                Object rawCursor = data.opt("after");
                long cursor = rawCursor instanceof Number ? ((Number) rawCursor).longValue() : -1;
                if (!(rawCursor instanceof Number) || ((Number) rawCursor).doubleValue() != cursor
                        || cursor != last || cursor <= after || items.length() == 0) { fail(read); return; }
                fetch(read, cursor, page + 1);
                return;
            }
            if (!finish(read)) return;
            nextCheck = SystemClock.elapsedRealtime() + REFRESH_MS;
            if (!read.choices.equals(choices)) {
                choices = Collections.unmodifiableMap(read.choices);
                BadgesRepository.INSTANCE.presentationChanged();
            }
            setState(State.READY);
        });
    }

    static void select(int account, long owner, int rows, List<SupporterBadge> selection, boolean hidden, boolean orbit,
                       List<SupporterBadge> orbitSelection, SharedLocalPremium.GiftResult result) {
        if (!editable()) { result.done(null, "unavailable"); return; }
        if (!BadgesRepository.INSTANCE.transferOwnershipReady()) { result.done(null, "ownership_pending"); return; }
        List<SupporterBadge> selected = List.copyOf(selection);
        List<SupporterBadge> selectedOrbit = orbitSelection == null ? null : List.copyOf(orbitSelection);
        List<SupporterBadge> owned = BadgesRepository.INSTANCE.collectionOf(owner);
        if (UserConfig.getInstance(account).getClientUserId() != owner || rows < 1 || rows > 2
                || selected.size() > rows * COLUMNS || !owned.containsAll(selected)
                || selectedOrbit != null && (selectedOrbit.size() > COLUMNS * 2 || !owned.containsAll(selectedOrbit))) {
            result.done(null, "not_owner");
            return;
        }
        try {
            JSONObject body = new JSONObject().put("rows", rows).put("captions", encodeCaptions(selected))
                    .put("hidden", hidden).put("orbit", orbit);
            if (selectedOrbit != null) body.put("orbit_captions", encodeCaptions(selectedOrbit));
            SharedLocalPremium.selectSealShowcase(account, body, (data, error) -> {
                Choice confirmed = parse(data);
                if (data == null || !data.optBoolean("ok") || !(data.opt("hidden") instanceof Boolean) || !(data.opt("orbit") instanceof Boolean)
                        || confirmed == null || confirmed.rows() != rows || !confirmed.captions().equals(selected)
                        || confirmed.hidden() != hidden || confirmed.orbit() != orbit
                        || selectedOrbit != null && !selectedOrbit.equals(confirmed.orbitCaptions())) {
                    result.done(null, error);
                    return;
                }
                if (UserConfig.getInstance(account).getClientUserId() != owner) {
                    result.done(null, "not_owner");
                    return;
                }
                if (active != null) finish(active);
                HashMap<Long, Choice> next = new HashMap<>(choices);
                next.put(owner, confirmed);
                choices = Collections.unmodifiableMap(next);
                BadgesRepository.INSTANCE.presentationChanged();
                setState(State.READY);
                refresh(true);
                result.done(data, null);
            });
        } catch (Exception e) {
            result.done(null, "bad_showcase");
        }
    }

    private static JSONArray encodeCaptions(List<SupporterBadge> selected) {
        JSONArray array = new JSONArray();
        EnumSet<SupporterBadge.Kind> kinds = EnumSet.noneOf(SupporterBadge.Kind.class);
        for (SupporterBadge badge : selected) {
            if (!kinds.add(badge.kind)) throw new IllegalArgumentException("duplicate seal kind");
            array.put(badge.caption());
        }
        return array;
    }

    private SealShowcases() {}
}
