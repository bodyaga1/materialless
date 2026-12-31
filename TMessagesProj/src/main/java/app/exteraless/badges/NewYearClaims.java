package app.exteraless.badges;

import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserConfig;

import app.exteraless.premium.SharedLocalPremium;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Append-only signed New Year grants. Presentation preferences and unsigned network rows never confer ownership. */
final class NewYearClaims {
    enum State { UNKNOWN, UPCOMING, OPEN, CLOSED, UNAVAILABLE }
    private static final long START = NewYearGrant.FIRST_DAY.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
    private static final long END = NewYearGrant.LAST_DAY.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
    private static final String CACHE = "new_year_2027_verified_grants";
    private static final long REFRESH_MS = 5 * 60_000L;
    private static final ExecutorService verification = Executors.newSingleThreadExecutor();
    private static volatile Map<Long, NewYearGrant> grants = Collections.emptyMap();
    private static final Map<Integer, Long> ownersBySerial = new HashMap<>();
    private static boolean initialized, loading, cacheLoading;
    private static long checkedAt = -1, cursor, serverTime, receivedAt;
    private static boolean serverConfigured, statusFailed;
    private static State lastState = State.UNKNOWN;

    static boolean configured() {
        return !NewYearGrant.ISSUER_PUBLIC_KEY.isEmpty();
    }

    static SupporterBadge owned(long owner) {
        NewYearGrant grant = grants.get(owner);
        return grant == null ? null : grant.badge;
    }

    /** Snapshot of verified campaign recipients; never exposes mutable grants. */
    static java.util.Set<Long> owners() {
        return grants.keySet();
    }

    static State state() {
        if (!configured()) return State.UNAVAILABLE;
        if (serverTime == 0) return statusFailed ? State.UNAVAILABLE : State.UNKNOWN;
        long estimate = serverTime + Math.max(0, SystemClock.elapsedRealtime() - receivedAt);
        if (estimate < START) return State.UPCOMING;
        if (estimate >= END) return State.CLOSED;
        return serverConfigured ? State.OPEN : State.UNAVAILABLE;
    }

    private static void updateStatus(JSONObject data) {
        if (data.optLong("starts_at") != START || data.optLong("ends_at") != END
                || data.optLong("server_time") <= 0) return;
        serverTime = data.optLong("server_time");
        receivedAt = SystemClock.elapsedRealtime();
        serverConfigured = data.optBoolean("configured");
        statusFailed = false;
    }

    private static void statusChanged() {
        State state = state();
        if (lastState != state) {
            lastState = state;
            BadgesRepository.INSTANCE.presentationChanged();
        }
    }

    static void retry() {
        AndroidUtilities.runOnUIThread(() -> { checkedAt = -1; refresh(); });
    }

    /** Fetch public grants using an append-only publication cursor (not the allocation serial). */
    static void refresh() {
        if (!configured()) return;
        AndroidUtilities.runOnUIThread(() -> {
            if (!initialized) {
                initialized = cacheLoading = true;
                verification.execute(() -> {
                    ArrayList<NewYearGrant> verified = new ArrayList<>();
                    try {
                        JSONArray rows = new JSONArray(BadgesConfig.get(CACHE, "[]"));
                        for (int i = 0; i < rows.length(); i++) {
                            NewYearGrant grant = NewYearGrant.verify(rows.optJSONObject(i), NewYearGrant.ISSUER_PUBLIC_KEY);
                            if (grant != null) verified.add(grant);
                        }
                    } catch (Exception ignored) {}
                    AndroidUtilities.runOnUIThread(() -> {
                        cacheLoading = false;
                        merge(verified, false);
                        refresh();
                    });
                });
                return;
            }
            statusChanged();
            long now = SystemClock.elapsedRealtime();
            if (cacheLoading || loading || checkedAt >= 0 && now - checkedAt < REFRESH_MS) return;
            loading = true;
            checkedAt = now;
            fetch(0);
        });
    }

    private static void fetch(int pages) {
        final long after = cursor;
        SharedLocalPremium.requestNewYearGrants(UserConfig.selectedAccount, after, (data, error) -> {
            if (data == null) { loading = false; statusFailed = true; statusChanged(); return; }
            updateStatus(data);
            statusChanged();
            verification.execute(() -> {
                ArrayList<NewYearGrant> verified = new ArrayList<>();
                JSONArray rows = data.optJSONArray("grants");
                long last = after;
                boolean valid = rows != null && rows.length() <= 150;
                if (valid) for (int i = 0; i < rows.length(); i++) {
                    JSONObject row = rows.optJSONObject(i);
                    NewYearGrant grant = NewYearGrant.verify(row, NewYearGrant.ISSUER_PUBLIC_KEY);
                    long position = row == null ? 0 : row.optLong("cursor");
                    if (grant == null || position <= last) { valid = false; break; }
                    verified.add(grant);
                    last = position;
                }
                long next = data.optLong("after", 0);
                if (next != 0 && (next != last || next <= after)) valid = false;
                final boolean verifiedPage = valid;
                final long finalLast = last;
                AndroidUtilities.runOnUIThread(() -> {
                    if (!verifiedPage || !merge(verified, true)) { loading = false; return; }
                    cursor = finalLast;
                    if (next != 0 && pages < 24) fetch(pages + 1);
                    else {
                        loading = false;
                        if (next != 0) checkedAt = -1;
                    }
                });
            });
        });
    }

    /** The same signed immutable row may be replayed; conflicting serials or owners cannot replace one. */
    private static boolean merge(List<NewYearGrant> verified, boolean save) {
        HashMap<Long, NewYearGrant> next = new HashMap<>(grants);
        HashMap<Integer, Long> serials = new HashMap<>(ownersBySerial);
        boolean changed = false;
        for (NewYearGrant grant : verified) {
            NewYearGrant prior = next.get(grant.owner);
            Long oldOwner = serials.get(grant.badge.number);
            if (prior != null && !prior.badge.equals(grant.badge) || oldOwner != null && oldOwner != grant.owner) return false;
            if (prior == null) {
                next.put(grant.owner, grant);
                serials.put(grant.badge.number, grant.owner);
                changed = true;
            }
        }
        if (changed) {
            Map<Long, NewYearGrant> snapshot = Collections.unmodifiableMap(next);
            grants = snapshot;
            ownersBySerial.clear();
            ownersBySerial.putAll(serials);
            if (save) verification.execute(() -> {
                try {
                    JSONArray cache = new JSONArray();
                    for (NewYearGrant grant : snapshot.values()) cache.put(grant.json());
                    BadgesConfig.set(CACHE, cache.toString());
                } catch (Exception ignored) {}
            });
            BadgesRepository.INSTANCE.presentationChanged();
        }
        return true;
    }

    static void claim(int account, long owner, SharedLocalPremium.GiftResult result) {
        if (!configured() || UserConfig.getInstance(account).getClientUserId() != owner) {
            result.done(null, "not_owner");
            return;
        }
        SharedLocalPremium.claimNewYearGrant(account, (data, error) -> {
            if (data == null) { result.done(null, error); return; }
            updateStatus(data);
            statusChanged();
            JSONObject row = data.optJSONObject("grant");
            verification.execute(() -> {
                NewYearGrant grant = NewYearGrant.verify(row, NewYearGrant.ISSUER_PUBLIC_KEY);
                AndroidUtilities.runOnUIThread(() -> {
                    if (grant == null || grant.owner != owner || UserConfig.getInstance(account).getClientUserId() != owner
                            || !merge(Collections.singletonList(grant), true)) {
                        result.done(null, "invalid_grant");
                        return;
                    }
                    // Ownership is already persisted/signed; preference synchronization remains independent.
                    result.done(data, null);
                });
            });
        });
    }
}
