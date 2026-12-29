package app.exteraless.premium;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.function.LongSupplier;

/** UI-thread-only cache for public shared appearance, including short-lived misses. */
final class SharedAppearanceCache<T> {
    private static final int MAX_ENTRIES = 256;
    private static final long ERROR_RETRY_MS = 30_000L;
    private static final long MISS_RETRY_MS = 10_000L;

    private record Entry<T>(T value, long expiresAt, boolean confirmed, long retryAt) {}

    static final class Load {
        private final LinkedHashSet<Runnable> listeners;

        private Load(LinkedHashSet<Runnable> listeners) {
            this.listeners = listeners;
        }
    }

    private final long ttlMs;
    private final LongSupplier now;
    private final LinkedHashMap<Long, Entry<T>> entries = new LinkedHashMap<>(32, .75f, true);
    private final HashMap<Long, Load> loads = new HashMap<>();

    SharedAppearanceCache(long ttlMs, LongSupplier now) {
        this.ttlMs = ttlMs;
        this.now = now;
    }

    private Entry<T> freshEntry(long userId) {
        Entry<T> entry = entries.get(userId);
        if (entry != null && entry.expiresAt() <= now.getAsLong()) {
            entries.remove(userId);
            return null;
        }
        return entry;
    }

    T get(long userId) {
        Entry<T> entry = freshEntry(userId);
        return entry == null || !entry.confirmed() ? null : entry.value();
    }

    /** Time until a new fetch is allowed; transient errors remain distinct from confirmed misses. */
    long refreshDelay(long userId) {
        Entry<T> entry = freshEntry(userId);
        return entry == null ? 0 : Math.max(0, (entry.retryAt() == 0 ? entry.expiresAt() : entry.retryAt()) - now.getAsLong());
    }

    /** Returns the work to start, or null if already cached, backing off or coalesced. */
    Load start(long userId, Runnable listener) {
        return start(userId, listener, false);
    }

    /** Explicit profile entry revalidates even a recent success or miss; transient failures retain their backoff. */
    boolean canRevalidate(long userId) {
        Entry<T> entry = freshEntry(userId);
        return entry == null || entry.confirmed() && (entry.retryAt() == 0 || entry.retryAt() <= now.getAsLong());
    }

    Load start(long userId, Runnable listener, boolean revalidate) {
        Entry<T> entry = freshEntry(userId);
        if (entry != null && (revalidate ? !canRevalidate(userId) : refreshDelay(userId) > 0)) return null;
        Load existing = loads.get(userId);
        if (existing != null) {
            // Bind/attach/layout can register the same view callback before this read completes.
            existing.listeners.add(listener);
            return null;
        }
        LinkedHashSet<Runnable> listeners = new LinkedHashSet<>();
        listeners.add(listener);
        Load load = new Load(listeners);
        loads.put(userId, load);
        return load;
    }

    /** Replaces any in-flight read so its response cannot restore invalid data. */
    Load invalidate(long userId) {
        entries.remove(userId);
        Load old = loads.get(userId);
        if (old == null) return null;
        Load current = new Load(old.listeners);
        loads.put(userId, current);
        return current;
    }

    boolean complete(long userId, Load load, T value, boolean cacheable) {
        if (loads.get(userId) != load) return false;
        loads.remove(userId);
        long time = now.getAsLong();
        Entry<T> previous = freshEntry(userId);
        if (!cacheable && previous != null && previous.confirmed() && previous.value() != null) {
            // A transient error on an explicit revalidation does not erase the still-valid
            // confirmed design or extend its original expiry. A real 404 clears immediately.
            entries.put(userId, new Entry<>(previous.value(), previous.expiresAt(), true,
                    Math.min(previous.expiresAt(), time + ERROR_RETRY_MS)));
        } else {
            long lifetime = !cacheable ? Math.min(ttlMs, ERROR_RETRY_MS)
                    : value == null ? Math.min(ttlMs, MISS_RETRY_MS) : ttlMs;
            entries.put(userId, new Entry<>(cacheable ? value : null, time + lifetime, cacheable, 0));
        }
        if (entries.size() > MAX_ENTRIES) entries.remove(entries.keySet().iterator().next());
        for (Runnable listener : load.listeners) listener.run();
        return true;
    }
}
