package app.exteraless.badges;

import android.os.SystemClock;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserConfig;

import app.exteraless.premium.SharedLocalPremium;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** No cached transfer permissions: a cold start or expired proof hides transferable seals. */
final class SealTransferLedger {
    private static final ExecutorService verification = Executors.newSingleThreadExecutor();
    private static final long REFRESH_MS = 40_000;
    private static volatile Verified current;
    private static long lastCheck = -1, highestVersion, highestIssued, lastCatalogueAttempt = -1;
    private static boolean loading;
    private static String requestedCatalogue = "";

    private static final class Verified {
        final SealTransferProof proof;
        final long validUntil;
        Verified(SealTransferProof proof, long validUntil) { this.proof = proof; this.validUntil = validUntil; }
    }

    static SealTransferProof current(String fingerprint, long revision) {
        Verified value = current;
        if (value == null || value.validUntil <= SystemClock.elapsedRealtime() || revision != value.proof.revision
                || !value.proof.catalogue.equals(fingerprint)) return null;
        return value.proof;
    }

    static void refresh() { refresh(false); }

    static void refresh(boolean force) {
        if (!SealTransferProof.configured()) return;
        AndroidUtilities.runOnUIThread(() -> {
            long now = SystemClock.elapsedRealtime();
            if (loading || !force && lastCheck >= 0 && now - lastCheck < REFRESH_MS) return;
            loading = true;
            lastCheck = now;
            SharedLocalPremium.requestSealTransfers(UserConfig.selectedAccount, "proof", null, (data, error) -> {
                if (data == null) { loading = false; return; }
                verify(data, passed -> loading = false);
            });
        });
    }

    interface Result { void done(boolean verified); }

    /** Accept responses carry the same signed proof as the public read. */
    static void verify(JSONObject data, Result callback) {
        if (!SealTransferProof.configured()) { callback.done(false); return; }
        verification.execute(() -> {
            SealTransferProof proof = SealTransferProof.verify(data, SealTransferProof.ISSUER_PUBLIC_KEY, System.currentTimeMillis());
            AndroidUtilities.runOnUIThread(() -> {
                if (proof == null) { callback.done(false); return; }
                if (proof.version < highestVersion || proof.version == highestVersion && proof.issued < highestIssued) {
                    // A more recent valid snapshot has already won the race.
                    Verified value = current;
                    callback.done(value != null && value.validUntil > SystemClock.elapsedRealtime()
                            && BadgesRepository.INSTANCE.transferOwnershipReady());
                    return;
                }
                long remaining = Math.min(proof.expires - proof.issued, proof.expires - System.currentTimeMillis());
                if (remaining <= 0) { callback.done(false); return; }
                highestVersion = proof.version;
                highestIssued = proof.issued;
                Verified value = new Verified(proof, SystemClock.elapsedRealtime() + remaining);
                current = value;
                BadgesRepository.INSTANCE.presentationChanged();
                AndroidUtilities.runOnUIThread(() -> {
                    if (current == value && value.validUntil <= SystemClock.elapsedRealtime()) {
                        current = null;
                        BadgesRepository.INSTANCE.presentationChanged();
                    }
                }, remaining + 1);
                boolean matches = BadgesRepository.INSTANCE.transferOwnershipReady();
                long elapsed = SystemClock.elapsedRealtime();
                if (!matches && (!requestedCatalogue.equals(proof.catalogue) || lastCatalogueAttempt < 0
                        || elapsed - lastCatalogueAttempt >= 30_000)) {
                    requestedCatalogue = proof.catalogue;
                    lastCatalogueAttempt = elapsed;
                    BadgesRepository.INSTANCE.refresh(null);
                } else if (matches) requestedCatalogue = "";
                callback.done(matches);
            });
        });
    }
}
