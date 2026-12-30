package app.exteraless.premium;

public final class SharedAppearanceCacheTest {
    private static final long ID = 11L;
    private static final long TTL_MS = 300_000L;

    public static void main(String[] args) {
        testExpiredAppearanceIsNotRenderedAndFailureIsNotCached();
        testRevocationRejectsOldResponsesAndPreservesWaiters();
        testExplicitRefreshAndTransientFailure();
    }

    private static void testExpiredAppearanceIsNotRenderedAndFailureIsNotCached() {
        long[] now = {25L};
        int[] callbacks = {0}, otherCallbacks = {0};
        Runnable updated = () -> callbacks[0]++;
        Runnable other = () -> otherCallbacks[0]++;
        SharedAppearanceCache<String> cache = new SharedAppearanceCache<>(TTL_MS, () -> now[0]);
        SharedAppearanceCache.Load initial = cache.start(ID, updated);
        expect(initial != null && cache.start(ID, updated) == null && cache.start(ID, other) == null,
                "coalesce repeated and distinct concurrent reads");
        cache.complete(ID, initial, "shared", true);
        expect("shared".equals(cache.get(ID)) && callbacks[0] == 1 && otherCallbacks[0] == 1,
                "each distinct view receives fresh appearance, only once");

        now[0] += TTL_MS;
        expect(cache.get(ID) == null, "expired data must not render before a refresh");
        SharedAppearanceCache.Load refresh = cache.start(ID, updated);
        expect(refresh != null, "expiry must allow a new read");
        cache.complete(ID, refresh, null, false);
        expect(cache.get(ID) == null && callbacks[0] == 2, "a failed refresh cannot restore shared appearance");
        expect(cache.refreshDelay(ID) == 30_000L && cache.start(ID, updated) == null,
                "transient failure backs off instead of causing a callback-triggered request loop");
        now[0] += 29_999L;
        expect(cache.refreshDelay(ID) == 1L && cache.start(ID, updated) == null, "bounded retry delay");
        now[0]++;
        expect(cache.refreshDelay(ID) == 0L && cache.start(ID, updated) != null, "failure retries before confirmed TTL");
    }

    private static void testRevocationRejectsOldResponsesAndPreservesWaiters() {
        long[] now = {50L};
        int[] callbacks = {0}, otherCallbacks = {0};
        Runnable updated = () -> callbacks[0]++;
        Runnable other = () -> otherCallbacks[0]++;
        SharedAppearanceCache<String> cache = new SharedAppearanceCache<>(TTL_MS, () -> now[0]);
        SharedAppearanceCache.Load before = cache.start(ID, updated);
        SharedAppearanceCache.Load after = cache.invalidate(ID);
        expect(after != null && after != before, "invalidate replaces the pending read");
        expect(cache.start(ID, updated) == null && cache.start(ID, other) == null,
                "existing and new waiters join the replacement read");

        cache.complete(ID, before, "shared-before-opt-out", true);
        expect(cache.get(ID) == null && callbacks[0] == 0 && otherCallbacks[0] == 0, "a superseded result cannot repopulate the cache");
        cache.complete(ID, after, null, true);
        cache.complete(ID, before, "shared-before-opt-out", true);
        expect(cache.get(ID) == null && callbacks[0] == 1 && otherCallbacks[0] == 1, "honor the miss and notify each reader exactly once");
        expect(cache.start(ID, updated) == null, "a confirmed miss is cached");
        now[0] += TTL_MS;
        expect(cache.start(ID, updated) != null, "a confirmed miss expires");
    }

    private static void testExplicitRefreshAndTransientFailure() {
        long[] now = {100L};
        int[] callbacks = {0};
        Runnable listener = () -> callbacks[0]++;
        SharedAppearanceCache<String> cache = new SharedAppearanceCache<>(TTL_MS, () -> now[0]);
        cache.complete(ID, cache.start(ID, listener), null, true);
        expect(cache.refreshDelay(ID) == 10_000 && cache.start(ID, listener) == null, "short confirmed miss");
        SharedAppearanceCache.Load fresh = cache.start(ID, listener, true);
        expect(fresh != null, "new profile visit bypasses stale miss");
        expect(cache.start(ID, listener, true) == null, "concurrent explicit visits coalesce");
        cache.complete(ID, fresh, "published", true);
        expect("published".equals(cache.get(ID)), "newly published appearance immediately visible");
        now[0] += 10;
        fresh = cache.start(ID, listener, true);
        expect(fresh != null && "published".equals(cache.get(ID)), "keep confirmed profile while revalidating");
        cache.complete(ID, fresh, null, false);
        expect("published".equals(cache.get(ID)) && !cache.canRevalidate(ID) && cache.refreshDelay(ID)==30_000,
                "transient refresh does not erase confirmed profile and retries in bounded time");
        now[0] += 30_000;
        fresh = cache.start(ID, listener);
        expect(fresh != null, "timed revalidation retries after error");
        cache.complete(ID, fresh, null, true);
        expect(cache.get(ID) == null, "genuine public deletion immediately clears confirmed profile");
        cache.complete(ID, cache.start(ID, listener, true), "again", true);
        long expires = now[0] + TTL_MS;
        now[0] = expires - 1;
        cache.complete(ID, cache.start(ID, listener, true), null, false);
        expect("again".equals(cache.get(ID)) && cache.refreshDelay(ID) == 1, "error never extends validity");
        now[0]++;
        expect(cache.get(ID) == null, "original expiry preserved");
    }

    private static void expect(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
