package app.exteraless.badges;

import android.os.SystemClock;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserConfig;

import app.exteraless.premium.SharedLocalPremium;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** Only an unexpired, signed proof for the exact official catalogue conveys ownership. */
final class SealTransferLedger {
    private static final ExecutorService verification = Executors.newSingleThreadExecutor();
    // The issuer's lease is 90s and its response can be cached for 15s.
    // Renew with enough time left for a slow read/retry, independently of the
    // catalogue's 30s auto-tick (40s throttling there meant 60s between reads).
    private static final long RENEW_AHEAD_MS = 40_000, MAX_REFRESH_MS = 40_000;
    private static final long RETRY_MS = 5_000, MAX_RETRY_MS = 30_000, READ_TIMEOUT_MS = 25_000;
    private static volatile Verified current;
    // Keep the rollback/equivocation fence even once a lease expires.
    private static SealTransferProof highestProof;
    private static long nextCheck, scheduledAt = Long.MAX_VALUE, lastCatalogueAttempt = -1;
    private static int failures;
    private static boolean loading, catalogueLoading;
    private static volatile boolean readFailed;
    private static volatile String readError = "";
    private static Read activeRead;

    private static final class Read {
        final Runnable timeout = () -> finishRead(this, false, "timeout");
    }
    private static final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    static boolean readFailed() { return readFailed; }
    static String readError() { return readError; }
    static void addListener(Runnable listener) { listeners.addIfAbsent(listener); }
    static void removeListener(Runnable listener) { listeners.remove(listener); }
    private static void setReadFailed(boolean failed) {
        setReadFailed(failed, failed ? "unverified" : "");
    }
    private static void setReadFailed(boolean failed, String error) {
        if (failed == readFailed && error.equals(readError)) return;
        readError = error;
        readFailed = failed;
        for (Runnable listener : listeners) listener.run();
    }

    private static String requestedCatalogue = "";

    private static final class Verified {
        final SealTransferProof proof;
        final long validUntil;
        Verified(SealTransferProof proof, long validUntil) { this.proof = proof; this.validUntil = validUntil; }
        boolean valid(long now) { return validUntil > now && proof.expires > System.currentTimeMillis(); }
    }

    private static final Runnable refreshTick = () -> {
        scheduledAt = Long.MAX_VALUE;
        refreshOnUi(false);
    };

    static SealTransferProof current(String fingerprint, long revision) {
        Verified value = current;
        if (value == null || !value.valid(SystemClock.elapsedRealtime()) || revision != value.proof.revision
                || !value.proof.catalogue.equals(fingerprint)) return null;
        return value.proof;
    }

    static void refresh() { refresh(false); }

    static void refresh(boolean force) {
        if (!SealTransferProof.configured()) return;
        AndroidUtilities.runOnUIThread(() -> refreshOnUi(force));
    }

    private static void schedule(long when) {
        if (scheduledAt == when) return;
        AndroidUtilities.cancelRunOnUIThread(refreshTick);
        scheduledAt = when;
        AndroidUtilities.runOnUIThread(refreshTick, Math.max(1, when - SystemClock.elapsedRealtime()));
    }

    private static void refreshOnUi(boolean force) {
        long now = SystemClock.elapsedRealtime();
        expire(current);
        if (loading) return;
        if (!force && now < nextCheck) {
            schedule(nextCheck);
            return;
        }
        loading = true;
        Read read = activeRead = new Read();
        AndroidUtilities.runOnUIThread(read.timeout, READ_TIMEOUT_MS);
        // A retry is a new pending read, not the previous failed one.
        setReadFailed(false);
        SharedLocalPremium.requestSealTransfers(UserConfig.selectedAccount, "proof", null, (data, error) -> {
            if (activeRead != read) return;
            if (data == null) {
                finishRead(read, false, safeReadError(error));
                return;
            }
            verify(data, ready -> finishRead(read, ready, ready ? "" : "unverified"), read);
        });
    }

    private static String safeReadError(String error) {
        // Never expose arbitrary server text, identifiers or credentials.
        if ("network".equals(error)) return "network";
        if ("transfer_unavailable".equals(error)) return "transfer_unavailable";
        if ("catalogue_unavailable".equals(error)) return "catalogue_unavailable";
        if ("http_403".equals(error)) return "http_403";
        return "server";
    }

    private static void finishRead(Read read, boolean ready, String error) {
        if (activeRead != read) return;
        activeRead = null;
        loading = false;
        AndroidUtilities.cancelRunOnUIThread(read.timeout);
        long now = SystemClock.elapsedRealtime();
        Verified value = current;
        // A genuine signed response for a different catalogue is not the
        // same as a malformed/invalid signature. Retain the ownership gate
        // while requesting the matching catalogue, and explain the actual state.
        if (!ready && "unverified".equals(error) && value != null && value.valid(now)
                && !BadgesRepository.INSTANCE.transferOwnershipReady()) {
            error = "catalogue_mismatch";
        }
        setReadFailed(!ready, error);
        if (ready && value != null && value.valid(now)) {
            failures = 0;
            nextCheck = Math.max(now + RETRY_MS, Math.min(now + MAX_REFRESH_MS, value.validUntil - RENEW_AHEAD_MS));
        } else {
            // Back off when offline, but keep trying promptly while the previous
            // verified snapshot still has a little time left.
            long delay = Math.min(MAX_RETRY_MS, RETRY_MS << failures);
            failures = Math.min(3, failures + 1);
            if (value != null && value.valid(now)) {
                delay = Math.max(RETRY_MS, Math.min(delay, value.validUntil - now - 10_000));
            }
            nextCheck = now + delay;
        }
        if (value != null && value.valid(now) && !BadgesRepository.INSTANCE.transferOwnershipReady()) {
            requestCatalogue(value.proof);
        }
        schedule(nextCheck);
    }

    /** Catalogue changed first: renew immediately instead of waiting for the ordinary interval. */
    static void catalogueChanged() {
        if (!SealTransferProof.configured()) return;
        AndroidUtilities.runOnUIThread(() -> {
            if (!BadgesRepository.INSTANCE.transferOwnershipReady()) {
                refreshOnUi(true);
            }
        });
    }

    private static void expire(Verified value) {
        if (value == null) return;
        BadgesRepository repository = BadgesRepository.INSTANCE;
        synchronized (repository) {
            if (current == value && !value.valid(SystemClock.elapsedRealtime())) {
                current = null;
                repository.presentationChanged();
            }
        }
    }

    private static void requestCatalogue(SealTransferProof proof) {
        if (BadgesRepository.INSTANCE.transferCatalogueObsolete(proof)) return;
        long now = SystemClock.elapsedRealtime();
        if (catalogueLoading || requestedCatalogue.equals(proof.catalogue) && lastCatalogueAttempt >= 0
                && now - lastCatalogueAttempt < 10_000) return;
        catalogueLoading = true;
        requestedCatalogue = proof.catalogue;
        lastCatalogueAttempt = now;
        BadgesRepository.INSTANCE.refresh((ok, message) -> {
            catalogueLoading = false;
            if (BadgesRepository.INSTANCE.transferOwnershipReady()) {
                requestedCatalogue = "";
                failures = 0;
                setReadFailed(false);
            }
            // A newer proof may have arrived while GitHub was responding.
            Verified value = current;
            if (value != null && value.valid(SystemClock.elapsedRealtime())
                    && !BadgesRepository.INSTANCE.transferOwnershipReady()
                    && !requestedCatalogue.equals(value.proof.catalogue)) {
                requestCatalogue(value.proof);
            }
        });
    }

    interface Result { void done(boolean verified); }

    /** Accept responses carry the same signed proof as the public read. */
    static void verify(JSONObject data, Result callback) {
        verify(data, callback, null);
    }

    private static void verify(JSONObject data, Result callback, Read read) {
        if (!SealTransferProof.configured()) { callback.done(false); return; }
        verification.execute(() -> {
            SealTransferProof proof = SealTransferProof.verify(data, SealTransferProof.ISSUER_PUBLIC_KEY, System.currentTimeMillis());
            AndroidUtilities.runOnUIThread(() -> {
                if (read != null && activeRead != read) return;
                if (proof == null) { callback.done(false); return; }
                BadgesRepository repository = BadgesRepository.INSTANCE;
                boolean matches;
                Verified value;
                synchronized (repository) {
                    // Both collections and proof publication use the repository
                    // lock, so one reader cannot see two different ownership
                    // states during the same enumeration.
                    SealTransferProof latest = highestProof;
                    if (repository.transferCatalogueObsolete(proof) ||
                            latest != null && (proof.revision == latest.revision && !proof.catalogue.equals(latest.catalogue)
                                || proof.version == latest.version && !proof.sameState(latest))) {
                        // Conflicting signed state is not a successful receipt.
                        callback.done(false);
                        return;
                    }
                    if (latest != null && (proof.version < latest.version || proof.revision < latest.revision
                            || proof.version == latest.version && proof.issued < latest.issued)) {
                        // The more recent already verified state wins. Do not
                        // replace or extend it with the older response.
                        callback.done(repository.transferOwnershipReady());
                        return;
                    }
                    if (latest != null && proof.version == latest.version && proof.issued == latest.issued) {
                        // An identical replay never resets a monotonic expiry.
                        callback.done(proof.expires == latest.expires && repository.transferOwnershipReady());
                        return;
                    }
                    long remaining = Math.min(proof.expires - proof.issued, proof.expires - System.currentTimeMillis());
                    if (remaining <= 0) { callback.done(false); return; }
                    boolean wasReady = repository.transferOwnershipReady();
                    highestProof = proof;
                    value = new Verified(proof, SystemClock.elapsedRealtime() + remaining);
                    current = value;
                    matches = repository.transferOwnershipReady();
                    // A renewed lease with exactly the same state is not a
                    // collection edit and need not reconstruct all 3D views.
                    if (wasReady != matches || matches && (latest == null || !proof.sameState(latest))) {
                        repository.presentationChanged();
                    }
                }
                // Do not continue attributing ownership from an older catalogue
                // once a signed proof reveals that it is no longer current.
                if (!matches) requestCatalogue(proof);
                else {
                    requestedCatalogue = "";
                    setReadFailed(false);
                }
                AndroidUtilities.runOnUIThread(() -> {
                    expire(value);
                    if (current == null) refreshOnUi(false);
                }, Math.max(1, value.validUntil - SystemClock.elapsedRealtime() + 1));
                if (!loading) {
                    // A successful acceptance can also renew the lease.
                    long now = SystemClock.elapsedRealtime();
                    nextCheck = Math.max(now + RETRY_MS, Math.min(now + MAX_REFRESH_MS, value.validUntil - RENEW_AHEAD_MS));
                    schedule(nextCheck);
                }
                callback.done(matches);
            });
        });
    }
}
