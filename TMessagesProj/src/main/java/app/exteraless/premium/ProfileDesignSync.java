package app.exteraless.premium;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;

import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.AvatarFrameStyle;
import app.exteraless.settingslist.AvatarPhotoCrop;
import app.exteraless.settingslist.ProfileStudioSettings;
import app.exteraless.settingslist.ProfileStudioStyle;
import app.exteraless.settingslist.PublicProfileDesign;

import java.util.HashMap;
import java.util.function.UnaryOperator;

/** Separate, opt-in design publication. It does not activate Local Premium.
 * Account-scoped snapshots prevent another account's global appearance edits from being published on resume. */
public final class ProfileDesignSync {
    private static final Object LOCK = new Object();
    // UI thread only. SharedLocalPremium serializes writes; callbacks are on UI.
    private static final HashMap<Long, Long> busy = new HashMap<>();
    private ProfileDesignSync() {}

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("materialless_public_design", Context.MODE_PRIVATE);
    }
    private static String key(long owner, String name) { return name + "_" + owner; }
    public static boolean enabled(long owner) { return owner > 0 && prefs().getBoolean(key(owner, "enabled"), false); }
    public static boolean pendingRemoval(long owner) { return owner > 0 && prefs().getBoolean(key(owner, "remove"), false); }
    public static boolean pending(long owner) { return owner > 0 && prefs().getBoolean(key(owner, "dirty"), false); }
    /** Last failure category; no network response, token or private data is persisted. */
    public static String lastFailure(long owner) { return prefs().getString(key(owner, "failure"), ""); }
    public static boolean verified(long owner) {
        return enabled(owner) && !pending(owner) && prefs().getLong(key(owner, "verified_revision"), -1) == revision(owner);
    }
    public static long revision(long owner) { return prefs().getLong(key(owner, "revision"), 0); }
    public static boolean needsReview(int account, long owner) {
        if (!enabled(owner)) return false;
        String binding = SharedLocalPremium.profileDesignSessionBinding(account, owner);
        return binding.isEmpty() || !binding.equals(prefs().getString(key(owner, "session"), ""));
    }
    public static PublicProfileDesign remote(long peer) {
        if (peer <= 0) return null;
        SharedLocalPremium.Appearance appearance = SharedLocalPremium.appearance(peer);
        return appearance == null ? null : appearance.design;
    }

    public static PublicProfileDesign ownSnapshot(long owner) {
        if (owner <= 0) return null;
        try { return PublicProfileDesign.decode(new JSONObject(prefs().getString(key(owner, "local"), ""))); }
        catch (Exception malformed) { return null; }
    }

    /** Local rendering before first share retains the existing shared-app preferences. */
    public static PublicProfileDesign own(int account) {
        long owner = UserConfig.getInstance(account).getClientUserId();
        PublicProfileDesign saved = ownSnapshot(owner);
        if (saved != null) return saved;
        int style = ProfileStudioStyle.withPosition(ProfileStudioSettings.read(account, owner), BuiltInFeatures.profileAvatarPosition() + 1);
        return new PublicProfileDesign(style, BuiltInFeatures.profileAvatarShape(), AvatarFrameStyle.current(), AvatarPhotoCrop.read().encode(),
                BuiltInFeatures.profileAvatarPalette(), owner > 0 && SharedLocalPremium.hideNameDecoration(owner));
    }

    /** Called only by reviewed self-editor / self-setting callbacks; never by a preference observer or another peer editor. */
    public static void editOwn(int account, long owner, UnaryOperator<PublicProfileDesign> change) {
        if (owner <= 0 || UserConfig.getInstance(account).getClientUserId() != owner) return;
        synchronized (LOCK) {
            PublicProfileDesign before = ownSnapshot(owner);
            if (before == null) return; // accounts that never shared retain their prior local/global behavior
            PublicProfileDesign after = change.apply(before);
            if (after == null || after.equals(before)) return;
            SharedPreferences.Editor edit = prefs().edit().putString(key(owner, "local"), after.encode().toString());
            // Do not modify the pending deletion generation merely by changing local design.
            if (enabled(owner)) edit.putLong(key(owner, "revision"), revision(owner) + 1).putBoolean(key(owner, "dirty"), true);
            if (!edit.commit()) return;
        }
        sync(account, owner, ignored -> {});
    }

    /** The Studio Save action explicitly discloses publication. No migration or resume enables it.
     * Without a link, save locally first and leave linking to the visible Studio flow. */
    public static void saveStudio(int account, long owner, PublicProfileDesign design, SharedLocalPremium.Result result) {
        final String binding;
        synchronized (LOCK) {
            if (owner <= 0 || UserConfig.getInstance(account).getClientUserId() != owner || design == null) {
                result.done(false); return;
            }
            SharedPreferences.Editor edit = prefs().edit().putString(key(owner, "local"), design.encode().toString());
            if (pendingRemoval(owner)) {
                // Never cancel an outstanding deletion or its generation.
                edit.commit();
                result.done(false); return;
            }
            binding = SharedLocalPremium.profileDesignSessionBinding(account, owner);
            edit.putLong(key(owner, "revision"), revision(owner) + 1);
            if (!binding.isEmpty()) {
                // Intent and the exact six-field snapshot are durable before the verified PUT.
                edit.putBoolean(key(owner, "enabled"), true).putBoolean(key(owner, "dirty"), true)
                        .putString(key(owner, "session"), binding);
            } else if (enabled(owner)) {
                // The old public copy may still exist. Do not silently link or change authority.
                edit.putBoolean(key(owner, "dirty"), true);
            }
            if (!edit.commit()) { result.done(false); return; }
        }
        if (binding.isEmpty()) { result.done(false); return; }
        sync(account, owner, result);
    }

    /** Exact displayed design, owner, session and revision, pinned before the confirmation. */
    public record Review(int account, long owner, long revision, PublicProfileDesign design, String binding) {
        public boolean needsLink() { return binding.isEmpty(); }
    }

    public static Review review(int account) {
        long owner = UserConfig.getInstance(account).getClientUserId();
        return new Review(account, owner, revision(owner), own(account).withHideStar(SharedLocalPremium.hideNameDecoration(owner)),
                SharedLocalPremium.profileDesignSessionBinding(account, owner));
    }

    private static boolean sameDesign(Review review) {
        return review.owner > 0 && UserConfig.getInstance(review.account).getClientUserId() == review.owner
                && revision(review.owner) == review.revision && !pendingRemoval(review.owner)
                && review.design.equals(own(review.account).withHideStar(SharedLocalPremium.hideNameDecoration(review.owner)));
    }

    /** Invoke only from the owner's disclosure confirmation. Link authority never leaks to the Local Premium appearance. */
    public static void confirm(Review review, SharedLocalPremium.Result result) {
        if (!sameDesign(review) || !review.binding.equals(SharedLocalPremium.profileDesignSessionBinding(review.account, review.owner))) {
            result.done(false); return;
        }
        if (review.needsLink()) {
            SharedLocalPremium.linkForGifts(review.account, ok -> {
                if (ok) enableReviewed(review, SharedLocalPremium.profileDesignSessionBinding(review.account, review.owner), result);
                else result.done(false);
            });
        } else enableReviewed(review, review.binding, result);
    }

    private static void enableReviewed(Review review, String binding, SharedLocalPremium.Result result) {
        int account = review.account;
        long owner = review.owner;
        synchronized (LOCK) {
            if (!sameDesign(review) || binding.isEmpty() || !binding.equals(SharedLocalPremium.profileDesignSessionBinding(account, owner))) {
                result.done(false); return;
            }
            // Persist possibly-visible intent before sending the request. Lost responses are retried and removable.
            if (!prefs().edit().putBoolean(key(owner, "enabled"), true).putBoolean(key(owner, "dirty"), true)
                    .putBoolean(key(owner, "remove"), false).putString(key(owner, "local"), review.design.encode().toString())
                    .putString(key(owner, "session"), binding).putLong(key(owner, "revision"), revision(owner) + 1).commit()) {
                result.done(false); return;
            }
        }
        sync(account, owner, result);
    }

    /** Explicit retry for the already-reviewed snapshot. Never enables a private or revoked design. */
    public static void republish(int account, long owner, SharedLocalPremium.Result result) {
        synchronized (LOCK) {
            if (owner <= 0 || UserConfig.getInstance(account).getClientUserId() != owner || !enabled(owner)
                    || pendingRemoval(owner) || needsReview(account, owner) || ownSnapshot(owner) == null
                    || !prefs().edit().putBoolean(key(owner, "dirty"), true)
                            .putLong(key(owner, "revision"), revision(owner) + 1).commit()) {
                result.done(false);
                return;
            }
        }
        sync(account, owner, result);
    }

    /** Opt-out is durable before DELETE and retries only for its owner. A new review is required to publish again. */
    public static void disable(int account, long owner, SharedLocalPremium.Result result) {
        synchronized (LOCK) {
            if (owner <= 0 || UserConfig.getInstance(account).getClientUserId() != owner) { result.done(false); return; }
            if (enabled(owner) && !prefs().edit().putBoolean(key(owner, "enabled"), false).putBoolean(key(owner, "remove"), true)
                    .putBoolean(key(owner, "dirty"), true).remove(key(owner, "session"))
                    .putLong(key(owner, "revision"), revision(owner) + 1).commit()) { result.done(false); return; }
        }
        sync(account, owner, result);
    }

    public static void resume(int currentAccount) {
        // Retry removals on active accounts irrespective of Local Premium and the selected slot.
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            long owner = UserConfig.getInstance(account).getClientUserId();
            if (owner > 0 && (pendingRemoval(owner) || account == currentAccount)) sync(account, owner, ignored -> {});
        }
    }

    public static void sync(int account, long owner, SharedLocalPremium.Result result) {
        final long attempt;
        final boolean remove;
        final String binding;
        final PublicProfileDesign snapshot;
        synchronized (LOCK) {
            if (owner <= 0 || UserConfig.getInstance(account).getClientUserId() != owner) { result.done(false); return; }
            if (!pending(owner)) { result.done(true); return; }
            if (busy.containsKey(owner)) { result.done(false); return; }
            remove = pendingRemoval(owner);
            if (!remove && (!enabled(owner) || needsReview(account, owner))) { result.done(false); return; }
            binding = SharedLocalPremium.profileDesignSessionBinding(account, owner);
            if (binding.isEmpty()) { result.done(false); return; }
            snapshot = remove ? null : ownSnapshot(owner);
            if (!remove && snapshot == null) { result.done(false); return; }
            attempt = revision(owner);
            busy.put(owner, attempt);
        }
        SharedLocalPremium.requestPublicProfileDesign(account, owner, binding, snapshot == null ? null : snapshot.encode(), () -> {
            synchronized (LOCK) {
                return revision(owner) == attempt && pending(owner) && (remove ? pendingRemoval(owner) : enabled(owner) && !needsReview(account, owner));
            }
        }, (success, failure) -> {
            boolean changed;
            synchronized (LOCK) {
                busy.remove(owner);
                changed = revision(owner) != attempt;
                if (!changed) {
                    SharedPreferences.Editor edit = prefs().edit();
                    if (success) {
                        edit.remove(key(owner, "failure")).putBoolean(key(owner, "dirty"), false);
                        if (remove) edit.putBoolean(key(owner, "remove"), false).remove(key(owner, "verified_revision"));
                        else edit.putLong(key(owner, "verified_revision"), attempt);
                    } else {
                        edit.putString(key(owner, "failure"), failure);
                    }
                    success = edit.commit() && success;
                }
            }
            result.done(success && !changed);
            // A newer change or removal queued during the request is a separate intent.
            if (changed) sync(account, owner, ignored -> {});
        });
    }
}
