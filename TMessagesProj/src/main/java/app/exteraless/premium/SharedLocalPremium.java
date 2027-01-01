package app.exteraless.premium;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.function.LongConsumer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.exteraless.settingslist.PublicProfileDesign;
import tw.nekomimi.nekogram.NekoConfig;
import xyz.nextalone.nagram.helper.LocalEmojiStatusData;
import xyz.nextalone.nagram.helper.LocalPeerColorHelper;
import xyz.nextalone.nagram.helper.LocalPremiumStatusHelper;

public final class SharedLocalPremium {
    private static final String BASE = "https://materialless.bonanalama.workers.dev";
    private static final String BOT = "materiallesspremiumbot";
    private static final long BOT_ID = 9270811972L;
    private static final String APPEARANCE = "/v1/me/appearance";
    private static final String PROFILE_DESIGN = "/v1/me/profile-design";
    private static final long CACHE_MS = 5 * 60_000L;

    private static final ExecutorService writes = Executors.newSingleThreadExecutor();
    private static final ExecutorService reads = Executors.newFixedThreadPool(2);
    // Expiring public ownership proofs must not queue behind a burst of profile
    // reads. The transfer ledger allows only one proof read at a time.
    private static final ExecutorService sealProofReads = Executors.newSingleThreadExecutor();
    // Public showcase refresh should not wait behind arbitrary profile/gift reads.
    private static final ExecutorService sealShowcaseReads = Executors.newSingleThreadExecutor();
    // Profile and subscription state below is accessed on the UI thread.
    private static final Object intentLock = new Object();
    private static final String APPEARANCE_REVIEW_EPOCH = "appearance_review_epoch";
    // Guarded by intentLock. In-memory invalidation remains effective even if
    // a preference write fails; the next admitted activation persists it.
    private static Long liveAppearanceReviewEpoch;
    private static boolean appearanceReviewEpochDurable = true;
    private static boolean appearanceReviewObservedEnabled;
    private static final ArrayList<LongConsumer> stateListeners = new ArrayList<>();
    private static final HashMap<Long, Boolean> changing = new HashMap<>();
    private static final SharedAppearanceCache<Appearance> profiles = new SharedAppearanceCache<>(CACHE_MS, SystemClock::elapsedRealtime);

    private record BadgeAccess(boolean allowed, long expires) {}
    private static final HashMap<Long, BadgeAccess> badgeAccess = new HashMap<>();

    private SharedLocalPremium() {}

    public interface Result {
        void done(boolean successful);
    }

    public static final class Appearance {
        public final Integer color;
        public final long emoji;
        public final boolean icon;
        public final PublicProfileDesign design;
        private final long statusDocumentId;
        private final int statusUntil;

        Appearance(JSONObject data) {
            int value = data.optInt("profile_color_id", -1);
            color = value >= 0 && value <= 255 ? value : null;
            emoji = readDocumentId(data, "profile_emoji_id");
            icon = data.optInt("show_premium_icon") == 1;
            design = PublicProfileDesign.decode(data);
            statusDocumentId = readDocumentId(data, "emoji_status_id");
            statusUntil = Math.max(0, data.optInt("emoji_status_until"));
        }

        public long activeStatusDocumentId() {
            return statusUntil == 0 || System.currentTimeMillis() / 1000 < statusUntil ? statusDocumentId : 0;
        }
    }

    public static boolean hideNameDecoration(long userId) {
        return prefs().getBoolean("hide_name_decoration_" + userId, false);
    }

    public static void setHideNameDecoration(int account, boolean hide) {
        long userId = UserConfig.getInstance(account).getClientUserId();
        if (userId <= 0) return;
        prefs().edit().putBoolean("hide_name_decoration_" + userId, hide).apply();
        appearanceChanged(account);
        ProfileDesignSync.editOwn(account, userId, design -> design.withHideStar(hide));
        for (int i = 0; i < UserConfig.MAX_ACCOUNT_COUNT; i++) {
            if (UserConfig.getInstance(i).isClientActivated()) {
                NotificationCenter.getInstance(i).postNotificationName(
                        NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_EMOJI_STATUS);
            }
        }
    }

    /** Resolves the name ornament without modifying Telegram's user or premium state. */
    public static TLRPC.EmojiStatus nameStatus(TLRPC.User user) {
        if (user == null || MessagesController.isSupportUser(user)) return null;
        long serverStatus = DialogObject.getEmojiStatusDocumentId(user.emoji_status);
        Appearance shared = appearance(user.id);
        boolean publicHide = !user.self && shared != null && shared.design != null && shared.design.hideStar();
        long documentId;
        if (LocalPremiumStatusHelper.isLocalUser(user.id)) {
            Long local = LocalPremiumStatusHelper.getDocumentId(user);
            boolean showLocal = local != null && !hideNameDecoration(user.id) && !publicHide;
            Long storedLocal = local != null ? local : LocalPremiumStatusHelper.getStoredDocumentId(user);
            // The local-only status is also cached in User.emoji_status, even after
            // disabling Local Premium or expiration. Preserve genuine server statuses.
            boolean cachedLocal = storedLocal != null && serverStatus == storedLocal;
            if (serverStatus != 0 && (user.premium || !cachedLocal || showLocal)) {
                return user.emoji_status;
            }
            documentId = showLocal ? local : 0;
        } else {
            if (serverStatus != 0) return user.emoji_status;
            documentId = shared != null && shared.icon && !publicHide ? shared.activeStatusDocumentId() : 0;
        }
        if (documentId == 0) return null;
        TLRPC.TL_emojiStatus status = new TLRPC.TL_emojiStatus();
        status.document_id = documentId;
        return status;
    }

    public static boolean showNameStar(TLRPC.User user) {
        if (user == null || MessagesController.isSupportUser(user)) return false;
        boolean local = LocalPremiumStatusHelper.isLocalUser(user.id);
        Appearance shared = appearance(user.id);
        // Actual Premium entitlement and genuine server status are unchanged. A foreign account's
        // explicitly published visibility wins even if that account also happens to be logged in here.
        if (local && hideNameDecoration(user.id)
                || !user.self && shared != null && shared.design != null && shared.design.hideStar()) return false;
        if (user.premium) return true;
        return local ? NekoConfig.localPremium.Bool() : shared != null && shared.icon;
    }

    public static void loadNameDecoration(TLRPC.User user, Runnable callback) {
        if (user != null && !user.bot && !UserObject.isDeleted(user)
                && !MessagesController.isSupportUser(user) && !user.self) {
            // isLocalUser means any activated slot, not the current viewer's self user.
            // Another signed-in account still needs this owner's public visibility record.
            load(user.id, callback);
        }
    }

    private static long readDocumentId(JSONObject data, String field) {
        try {
            // Android's JSONObject.optLong parses numeric strings through double, losing Telegram ID bits.
            return Math.max(0, Long.parseLong(data.optString(field, "")));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("materialless_local_premium", Context.MODE_PRIVATE);
    }

    private static AppearanceShareIntent intent(long userId) {
        SharedPreferences p = prefs();
        boolean pendingPublish = p.getBoolean("pending_publish_" + userId, false);
        return new AppearanceShareIntent(p.getLong("share_generation_" + userId, 0),
                p.getBoolean("published_" + userId, false),
                p.getBoolean("maybe_published_" + userId, pendingPublish),
                pendingPublish, p.getBoolean("pending_revoke_" + userId, false));
    }

    private static long appearanceReviewEpoch() {
        if (liveAppearanceReviewEpoch == null) liveAppearanceReviewEpoch = prefs().getLong(APPEARANCE_REVIEW_EPOCH, 0);
        return liveAppearanceReviewEpoch;
    }

    private static String appearanceIntentKey(long userId) { return "appearance_intent_" + userId; }
    private static String appearanceSessionKey(long userId) { return "appearance_session_" + userId; }

    private static String appearanceIntentBinding(long generation) { return appearanceReviewEpoch() + ":" + generation; }

    // The intent marker also covers explicit appearance linking before a token exists.
    // All callers hold intentLock.
    private static boolean hasAppearanceIntent(long userId, long generation) {
        return appearanceReviewEpochDurable && appearanceIntentBinding(generation).equals(prefs().getString(appearanceIntentKey(userId), ""));
    }

    private static String appearanceSessionBinding(long generation, String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder binding = new StringBuilder(appearanceIntentBinding(generation)).append(':');
            for (byte value : digest) {
                binding.append(Character.forDigit((value & 255) >>> 4, 16));
                binding.append(Character.forDigit(value & 15, 16));
            }
            return binding.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // Call while holding intentLock. An old or gift-only token is not appearance authorization.
    private static boolean hasAppearanceSession(long userId, long generation, String token) {
        return hasAppearanceIntent(userId, generation) && !token.isEmpty()
                && token.equals(prefs().getString("token_" + userId, ""))
                && appearanceSessionBinding(generation, token).equals(prefs().getString(appearanceSessionKey(userId), ""));
    }

    // Call while holding intentLock. Commit before sending a potentially publishing request.
    private static SharedPreferences.Editor writeIntent(SharedPreferences.Editor editor, long userId, AppearanceShareIntent state) {
        String key = appearanceSessionKey(userId);
        if (state.pendingRevoke() || (!state.published() && !state.pendingPublish()) || !hasAppearanceIntent(userId, state.generation())) {
            editor.remove(appearanceIntentKey(userId)).remove(key);
        } else if (!prefs().getString(key, "").startsWith(appearanceIntentBinding(state.generation()) + ":")) {
            editor.remove(key);
        }
        return editor.putLong("share_generation_" + userId, state.generation())
                .putBoolean("published_" + userId, state.published())
                .putBoolean("maybe_published_" + userId, state.maybePublished())
                .putBoolean("pending_publish_" + userId, state.pendingPublish())
                .putBoolean("pending_revoke_" + userId, state.pendingRevoke());
    }

    private static boolean saveIntent(long userId, AppearanceShareIntent state) {
        return writeIntent(prefs().edit(), userId, state).commit();
    }

    /** New explicit approval, not a retry. Persist the global epoch and this
     * generation's authority in the same commit, even before a token exists. */
    private static boolean saveAppearanceActivation(long userId, AppearanceShareIntent state, String token) {
        if (!token.equals(prefs().getString("token_" + userId, "")) || !state.canPublish(state.generation())) return false;
        appearanceReviewObservedEnabled = true;
        SharedPreferences.Editor editor = writeIntent(prefs().edit(), userId, state)
                .putLong(APPEARANCE_REVIEW_EPOCH, appearanceReviewEpoch())
                .putString(appearanceIntentKey(userId), appearanceIntentBinding(state.generation()));
        if (token.isEmpty()) editor.remove(appearanceSessionKey(userId));
        else editor.putString(appearanceSessionKey(userId), appearanceSessionBinding(state.generation(), token));
        boolean saved = editor.commit();
        if (saved) appearanceReviewEpochDurable = true;
        return saved;
    }

    /** Finish a previously authorized explicit appearance link in the same epoch. */
    private static boolean saveAppearanceSession(long userId, AppearanceShareIntent state, String token) {
        if (!hasAppearanceIntent(userId, state.generation()) || token.isEmpty()
                || !token.equals(prefs().getString("token_" + userId, "")) || !state.canPublish(state.generation())) return false;
        return writeIntent(prefs().edit(), userId, state)
                .putString(appearanceSessionKey(userId), appearanceSessionBinding(state.generation(), token)).commit();
    }

    private static void invalidateAppearanceSession(long userId, long generation) {
        // Never erase a newer explicit review or opt-out. Leave publication
        // evidence intact even if this generation can no longer publish.
        if (intent(userId).generation() == generation) prefs().edit().remove(appearanceSessionKey(userId)).commit();
    }

    public static boolean enabled(long userId) {
        synchronized (intentLock) {
            AppearanceShareIntent state = intent(userId);
            return state.published() && !state.pendingPublish() && !state.pendingRevoke()
                    && hasAppearanceSession(userId, state.generation(), prefs().getString("token_" + userId, ""));
        }
    }

    /** There may still be shared appearance, but this session cannot publish it. */
    public static boolean needsAppearanceReview(long userId) {
        synchronized (intentLock) {
            AppearanceShareIntent state = intent(userId);
            return !state.pendingRevoke() && (state.published() || state.maybePublished() || state.pendingPublish())
                    && !hasAppearanceSession(userId, state.generation(), prefs().getString("token_" + userId, ""));
        }
    }

    public static boolean pendingRevocation(long userId) {
        synchronized (intentLock) {
            return intent(userId).pendingRevoke();
        }
    }

    /** Other accounts (including signed-out accounts) may still need server removal. */
    public static boolean otherPendingRevocations(long userId) {
        synchronized (intentLock) {
            for (var entry : prefs().getAll().entrySet()) {
                String key = entry.getKey();
                if (key.startsWith("pending_revoke_") && Boolean.TRUE.equals(entry.getValue()) &&
                        !key.equals("pending_revoke_" + userId)) return true;
            }
            return false;
        }
    }

    private static boolean canPublish(int account, long userId, long generation) {
        synchronized (intentLock) {
            return NekoConfig.localPremium.Bool() && UserConfig.getInstance(account).getClientUserId() == userId
                    && intent(userId).canPublish(generation) && hasAppearanceIntent(userId, generation);
        }
    }

    public static void addStateListener(LongConsumer listener) {
        if (!stateListeners.contains(listener)) stateListeners.add(listener);
    }

    public static void removeStateListener(LongConsumer listener) {
        stateListeners.remove(listener);
    }

    private static void notifyStateChanged(long userId) {
        for (LongConsumer listener : new ArrayList<>(stateListeners)) listener.accept(userId);
    }

    public static boolean busy(long userId) {
        return changing.containsKey(userId);
    }

    public static Appearance appearance(long userId) {
        return profiles.get(userId);
    }

    /** Delay until another visible-profile lookup is due (zero also allows joining an in-flight lookup). */
    public static long appearanceRefreshDelay(long userId) {
        return userId <= 0 || userId == BOT_ID ? -1 : profiles.refreshDelay(userId);
    }

    public static void load(long userId, Runnable callback) {
        if (userId <= 0 || userId == BOT_ID) return;
        SharedAppearanceCache.Load work = profiles.start(userId, callback);
        if (work != null) fetchAppearance(userId, work);
    }

    /** Opening a visible profile is an explicit revalidation, including after switching accounts. */
    public static void loadFresh(long userId, Runnable callback) {
        if (userId <= 0 || userId == BOT_ID || !profiles.canRevalidate(userId)) {
            callback.run();
            return;
        }
        SharedAppearanceCache.Load work = profiles.start(userId, callback, true);
        if (work != null) fetchAppearance(userId, work);
    }

    private static void fetchAppearance(long userId, SharedAppearanceCache.Load work) {
        reads.execute(() -> {
            try {
                JSONObject data = request("GET", "/v1/profiles/" + userId, null, null, 404);
                Appearance appearance = data == null ? null : new Appearance(data);
                AndroidUtilities.runOnUIThread(() -> completeAppearance(userId, work, appearance, true));
            } catch (Exception e) {
                AndroidUtilities.runOnUIThread(() -> completeAppearance(userId, work, null, false));
            }
        });
    }

    private static boolean hidesPublishedStar(Appearance appearance) {
        return appearance != null && appearance.design != null && appearance.design.hideStar();
    }

    private static long sharedNameStatus(Appearance appearance) {
        return appearance != null && appearance.icon && !hidesPublishedStar(appearance) ? appearance.activeStatusDocumentId() : 0;
    }

    private static void completeAppearance(long userId, SharedAppearanceCache.Load work, Appearance value, boolean cacheable) {
        Appearance previous = profiles.get(userId);
        if (!profiles.complete(userId, work, value, cacheable)) return;
        Appearance current = profiles.get(userId);
        // A refresh launched by the profile can also change the already-bound chat and list
        // chrome. Notify those surfaces only when an effective decoration actually changes.
        if (hidesPublishedStar(previous) != hidesPublishedStar(current)
                || (previous != null && previous.icon) != (current != null && current.icon)
                || sharedNameStatus(previous) != sharedNameStatus(current)) {
            for (int i = 0; i < UserConfig.MAX_ACCOUNT_COUNT; i++) {
                if (UserConfig.getInstance(i).isClientActivated()) {
                    NotificationCenter.getInstance(i).postNotificationName(
                            NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_EMOJI_STATUS);
                }
            }
        }
    }

    private static void invalidateAppearance(long userId) {
        SharedAppearanceCache.Load work = profiles.invalidate(userId);
        if (work != null) fetchAppearance(userId, work);
    }

    /** Exact account/session evidence used to choose the confirmation disclosure. */
    static final class AppearanceLinkReview {
        private final int account;
        private final long userId, generation, epoch;
        private final String token;

        private AppearanceLinkReview(int account, long userId, long generation, long epoch, String token) {
            this.account = account;
            this.userId = userId;
            this.generation = generation;
            this.epoch = epoch;
            this.token = token;
        }

        boolean needsLink() { return token.isEmpty(); }
    }

    static AppearanceLinkReview reviewAppearanceLink(int account) {
        synchronized (intentLock) {
            long userId = UserConfig.getInstance(account).getClientUserId();
            if (NekoConfig.localPremium.Bool()) appearanceReviewObservedEnabled = true;
            return new AppearanceLinkReview(account, userId, intent(userId).generation(), appearanceReviewEpoch(),
                    prefs().getString("token_" + userId, ""));
        }
    }

    static boolean appearanceLinkChanged(AppearanceLinkReview review) {
        synchronized (intentLock) {
            return review.epoch != appearanceReviewEpoch()
                    || UserConfig.getInstance(review.account).getClientUserId() != review.userId
                    || !review.token.equals(prefs().getString("token_" + review.userId, ""));
        }
    }

    // Call while holding intentLock. A stale dialog cannot supersede opt-out.
    private static boolean canActivateReviewed(AppearanceLinkReview review) {
        AppearanceShareIntent state = intent(review.userId);
        return review.userId > 0 && NekoConfig.localPremium.Bool() && !appearanceLinkChanged(review)
                && !state.pendingRevoke() && state.generation() == review.generation;
    }

    static void activateReviewed(AppearanceLinkReview review, Result result) {
        int account = review.account;
        long userId = review.userId;
        TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
        synchronized (intentLock) {
            if (user == null || user.id != userId || busy(userId) || !canActivateReviewed(review)) {
                result.done(false);
                return;
            }
        }
        JSONObject data = appearanceFor(user);
        changing.put(userId, true);
        writes.execute(() -> {
            long generation = review.generation;
            try {
                synchronized (intentLock) {
                    // A read-side 401, a queued previous write, or opt-out may
                    // invalidate the review while this action waits on IO.
                    // Do not create a pending publication for a stale review.
                    if (!canActivateReviewed(review)) {
                        complete(account, userId, generation, false, result);
                        return;
                    }
                    AppearanceShareIntent state = intent(userId).activate();
                    // The exact session binding is committed atomically with
                    // pending/maybe-published. A later gift-only relink cannot
                    // obtain a retry even across process death.
                    boolean saved = saveAppearanceActivation(userId, review.needsLink() ? state : state.beforePut(), review.token);
                    if (!saved) throw new IOException();
                    generation = state.generation();
                }
                if (review.needsLink()) {
                    // Only this disclosure authorized a new service-bot command.
                    createLink(account, userId, true, generation, result);
                } else {
                    // Never reread a token here or fall through to createLink.
                    // The exact session and intent were admitted together above.
                    publishRequest(account, userId, true, review.token, data, generation, result);
                }
            } catch (Exception e) {
                clearUnauthorizedToken(userId, review.token, e);
                complete(account, userId, generation, false, result);
            }
        });
    }

    /** Activation without a linking disclosure can only use an existing session. */
    public static void activate(int account, Result result) {
        AppearanceLinkReview review = reviewAppearanceLink(account);
        if (review.needsLink()) result.done(false);
        else activateReviewed(review, result);
    }

    /** Only the explicit enable-and-publish confirmation may supersede a pending removal. */
    public static void activateAfterOptIn(int account, Result result) {
        long userId = UserConfig.getInstance(account).getClientUserId();
        if (userId <= 0 || !NekoConfig.localPremium.Bool()) {
            result.done(false);
            return;
        }
        synchronized (intentLock) {
            if (!NekoConfig.localPremium.Bool() || UserConfig.getInstance(account).getClientUserId() != userId) {
                result.done(false);
                return;
            }
            AppearanceShareIntent state = intent(userId).activate();
            String token = prefs().getString("token_" + userId, "");
            // Explicit opt-in may supersede removal, including when a previous
            // operation is busy. Bind its current session before any later retry.
            if (!saveAppearanceActivation(userId, state, token)) {
                // Do not turn the global setting back on over an unpersisted
                // opt-out epoch: a restart could otherwise revive old authority.
                if (!appearanceReviewEpochDurable) NekoConfig.localPremium.setConfigBool(false);
                result.done(false);
                return;
            }
        }
        startAppearanceChange(account, true, true, result);
    }

    public static boolean canAdministerBadges(int account) {
        long userId = UserConfig.getInstance(account).getClientUserId();
        BadgeAccess access = badgeAccess.get(userId);
        return hasGiftSession(account) && access != null && access.allowed && access.expires > SystemClock.elapsedRealtime();
    }

    public static void refreshBadgeAccess(int account, Result changed) {
        if (!hasGiftSession(account)) {
            changed.done(false);
            return;
        }
        long userId = UserConfig.getInstance(account).getClientUserId();
        BadgeAccess previous = badgeAccess.get(userId);
        if (previous != null && previous.expires > SystemClock.elapsedRealtime()) {
            changed.done(false);
            return;
        }
        String token = prefs().getString("token_" + userId, "");
        requestForAccount(account, "/v1/me/capabilities", null, true, (data, error) -> {
            if (UserConfig.getInstance(account).getClientUserId() != userId ||
                    !token.equals(prefs().getString("token_" + userId, ""))) {
                changed.done(previous != null && previous.allowed);
                return;
            }
            boolean allowed = data != null && data.optBoolean("badge_admin");
            badgeAccess.put(userId, new BadgeAccess(allowed, SystemClock.elapsedRealtime() + (allowed ? CACHE_MS : 30_000L)));
            changed.done(allowed || (previous != null && previous.allowed));
        });
    }

    // Retrying removal never requests a link or sends a bot command.
    public static void retryRevocation(int account, Result result) {
        startAppearanceChange(account, false, false, result);
    }

    private static void startAppearanceChange(int account, boolean enable, boolean allowLink, Result result) {
        TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
        if (user == null || busy(user.id)) {
            result.done(false);
            return;
        }
        long userId = user.id;
        long generation;
        synchronized (intentLock) {
            AppearanceShareIntent state = intent(userId);
            generation = state.generation();
            if (enable ? !canPublish(account, userId, generation) : !state.canRevoke(generation)) {
                result.done(false);
                return;
            }
            String token = prefs().getString("token_" + userId, "");
            if (enable && !(allowLink && token.isEmpty()) && !hasAppearanceSession(userId, generation, token)) {
                result.done(false);
                return;
            }
        }
        if (!hasGiftSession(account) && (!enable || !allowLink)) {
            result.done(false);
            return;
        }
        JSONObject data = enable ? appearanceFor(user) : null;
        changing.put(userId, enable);
        writes.execute(() -> {
            String token = prefs().getString("token_" + userId, "");
            try {
                if (enable && token.isEmpty() && allowLink && canPublish(account, userId, generation)) {
                    createLink(account, userId, true, generation, result);
                } else {
                    publish(account, userId, enable, token, data, generation, false, result);
                }
            } catch (Exception e) {
                clearUnauthorizedToken(userId, token, e);
                complete(account, userId, generation, false, result);
            }
        });
    }

    private static void clearUnauthorizedToken(long userId, String token, Exception error) {
        if (error instanceof HttpError failure && failure.status == 401 && !token.isEmpty()) {
            boolean removed = false;
            synchronized (intentLock) {
                if (token.equals(prefs().getString("token_" + userId, ""))) {
                    prefs().edit().remove("token_" + userId).remove(appearanceSessionKey(userId)).commit();
                    removed = true;
                }
            }
            if (removed) AndroidUtilities.runOnUIThread(() -> notifyStateChanged(userId));
        }
    }

    public static void appearanceChanged(int account) {
        TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
        if (user == null || !enabled(user.id) || !NekoConfig.localPremium.Bool()) return;
        JSONObject data = appearanceFor(user);
        writes.execute(() -> {
            String token;
            synchronized (intentLock) {
                AppearanceShareIntent state = intent(user.id);
                token = prefs().getString("token_" + user.id, "");
                if (!state.published() || state.pendingPublish() || state.pendingRevoke() || !NekoConfig.localPremium.Bool()
                        || UserConfig.getInstance(account).getClientUserId() != user.id
                        || !hasAppearanceSession(user.id, state.generation(), token)) return;
            }
            try {
                String snapshot = data.toString();
                if (snapshot.equals(prefs().getString("appearance_" + user.id, ""))) return;
                JSONObject response = request("PUT", APPEARANCE, token, data, 0);
                if (response.optInt("appearance_version") >= 2) {
                    prefs().edit().putString("appearance_" + user.id, snapshot).apply();
                }
                AndroidUtilities.runOnUIThread(() -> invalidateAppearance(user.id));
            } catch (Exception e) {
                clearUnauthorizedToken(user.id, token, e);
                // Foreground sync retries an appearance that has not been published.
            }
        });
    }

    public static void resumeSync(int currentAccount) {
        ProfileDesignSync.resume(currentAccount);
        if (!NekoConfig.localPremium.Bool()) {
            revokeWhenLocalPremiumDisabled();
            return;
        }
        synchronized (intentLock) { appearanceReviewObservedEnabled = true; }
        // A pending removal belongs to its Telegram user, not the current global Premium switch.
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            long userId = UserConfig.getInstance(account).getClientUserId();
            if (userId > 0 && pendingRevocation(userId) && hasGiftSession(account) && !busy(userId)) {
                retryRevocation(account, ignored -> {});
            }
        }
        long userId = UserConfig.getInstance(currentAccount).getClientUserId();
        boolean pendingPublish;
        synchronized (intentLock) {
            pendingPublish = intent(userId).pendingPublish();
        }
        if (pendingPublish && hasGiftSession(currentAccount) && !busy(userId)) {
            startAppearanceChange(currentAccount, true, false, ignored -> {});
        } else {
            appearanceChanged(currentAccount);
        }
    }

    public static void revokeWhenLocalPremiumDisabled() {
        if (NekoConfig.localPremium.Bool()) return;
        markAllRemovals(false);
        retryActiveRemovals(-1, ignored -> {});
    }

    /** Persist the opt-out before flipping the separate local configuration. */
    public static void disableLocalPremium(int callbackAccount, Result callback) {
        markAllRemovals(true);
        NekoConfig.localPremium.setConfigBool(false);
        retryActiveRemovals(callbackAccount, callback);
    }

    private static void markAllRemovals(boolean explicitOptOut) {
        HashSet<Long> changed = new HashSet<>();
        synchronized (intentLock) {
            HashSet<Long> knownUsers = new HashSet<>();
            // Include logged-out users: if that account is restored later, the old intent is still removal.
            for (String key : prefs().getAll().keySet()) {
                for (String prefix : new String[]{"published_", "pending_publish_", "maybe_published_", "pending_revoke_"}) {
                    if (key.startsWith(prefix)) {
                        try {
                            long id = Long.parseLong(key.substring(prefix.length()));
                            if (id > 0) knownUsers.add(id);
                        } catch (NumberFormatException ignored) {}
                        break;
                    }
                }
            }
            SharedPreferences.Editor editor = prefs().edit();
            for (long userId : knownUsers) {
                AppearanceShareIntent previous = intent(userId);
                AppearanceShareIntent next = previous.optOut();
                if (next != previous) {
                    writeIntent(editor, userId, next);
                    changed.add(userId);
                }
            }
            // Invalidate every outstanding review, including a gift-linked
            // account which has never had any per-user appearance state. An
            // already-off foreground resume with no live reviews or removal
            // work does not need another synchronous preference write.
            boolean advanceEpoch = explicitOptOut || appearanceReviewObservedEnabled || !changed.isEmpty();
            if (advanceEpoch) liveAppearanceReviewEpoch = appearanceReviewEpoch() + 1;
            boolean persistEpoch = advanceEpoch || !appearanceReviewEpochDurable;
            if (persistEpoch) editor.putLong(APPEARANCE_REVIEW_EPOCH, appearanceReviewEpoch());
            appearanceReviewObservedEnabled = false;
            // Also attempt the authenticated DELETE if local storage reports failure.
            // A confirmed removal is safer than postponing it; a failed request stays pending.
            if (persistEpoch || !changed.isEmpty()) {
                boolean saved = editor.commit();
                if (persistEpoch) appearanceReviewEpochDurable = saved;
            }
        }
        for (long userId : changed) notifyStateChanged(userId);
    }

    private static void retryActiveRemovals(int callbackAccount, Result callback) {
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            long userId = UserConfig.getInstance(account).getClientUserId();
            if (userId <= 0) continue;
            Result result = account == callbackAccount ? callback : ignored -> {};
            if (pendingRevocation(userId)) {
                if (hasGiftSession(account) && !busy(userId)) retryRevocation(account, result);
                else result.done(false);
            } else {
                result.done(true);
            }
        }
    }

    private static JSONObject appearanceFor(TLRPC.User user) {
        JSONObject data = new JSONObject();
        try {
            Integer color = LocalPeerColorHelper.getProfileColorId(user);
            Long emoji = LocalPeerColorHelper.getProfileEmojiId(user);
            data.put("profile_color_id", color == null || color < 0 ? JSONObject.NULL : color);
            data.put("profile_emoji_id", emoji == null || emoji == 0 ? JSONObject.NULL : Long.toString(emoji));
            boolean hidden = hideNameDecoration(user.id);
            LocalEmojiStatusData status = hidden ? null : LocalPremiumStatusHelper.getStatus(user);
            Long statusId = status == null ? null : status.getDocumentId();
            Integer statusUntil = status == null ? null : status.getUntil();
            data.put("emoji_status_id", statusId == null || statusId <= 0 ? JSONObject.NULL : Long.toString(statusId));
            data.put("emoji_status_until", statusUntil == null ? JSONObject.NULL : statusUntil);
            data.put("show_premium_icon", !hidden);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return data;
    }

    /** Independent public-design authorization: only the reviewed, exact session may PUT. */
    static String profileDesignSessionBinding(int account, long owner) {
        if (owner <= 0 || UserConfig.getInstance(account).getClientUserId() != owner) return "";
        String token = prefs().getString("token_" + owner, "");
        if (token.isEmpty()) return "";
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder binding = new StringBuilder();
            for (byte b : digest) binding.append(Character.forDigit((b & 255) >>> 4, 16)).append(Character.forDigit(b & 15, 16));
            return binding.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A PUT acknowledgement alone is not proof that another client can read the design. */
    interface ProfileDesignResult {
        void done(boolean successful, String failure);
    }

    static void requestPublicProfileDesign(int account, long owner, String binding, JSONObject body,
                                           java.util.function.BooleanSupplier stillCurrent, ProfileDesignResult result) {
        String token = prefs().getString("token_" + owner, "");
        if (token.isEmpty() || !binding.equals(profileDesignSessionBinding(account, owner))) {
            result.done(false, "session");
            return;
        }
        writes.execute(() -> {
            boolean ok = false;
            String failure = "session";
            boolean writeAcked = false;
            try {
                // Recheck identity, exact session and intent after waiting on other writes.
                if (UserConfig.getInstance(account).getClientUserId() == owner
                        && token.equals(prefs().getString("token_" + owner, "")) && stillCurrent.getAsBoolean()) {
                    JSONObject response = request(body == null ? "DELETE" : "PUT", PROFILE_DESIGN, token, body, 0);
                    if (response == null || !response.optBoolean("ok") || response.optInt("profile_design_version") != 1) {
                        failure = "ack";
                    } else {
                        writeAcked = true;
                        // Same unauthenticated public GET used by anyone opening the profile.
                        // Never send a token or read a private endpoint to verify publication.
                        JSONObject publicRow = request("GET", "/v1/profiles/" + owner, null, null, 404);
                        PublicProfileDesign published = PublicProfileDesign.decode(publicRow);
                        PublicProfileDesign expected = PublicProfileDesign.decode(body);
                        ok = body == null ? PublicProfileDesign.isAbsent(publicRow)
                                : expected != null && expected.equals(published);
                        failure = ok ? "" : "readback";
                    }
                }
            } catch (HttpError e) {
                if (!writeAcked) clearUnauthorizedToken(owner, token, e);
                failure = switch (e.status) {
                    case 401 -> writeAcked ? "blocked" : "session";
                    case 403 -> "blocked";
                    case 404, 405 -> "unsupported";
                    case 400 -> "invalid";
                    default -> "server";
                };
            } catch (Exception e) {
                failure = "network";
            }
            boolean success = ok;
            final String lastFailure = failure;
            AndroidUtilities.runOnUIThread(() -> {
                if (success) invalidateAppearance(owner);
                result.done(success, lastFailure);
            });
        });
    }

    public static boolean hasGiftSession(int account) {
        long userId = UserConfig.getInstance(account).getClientUserId();
        return userId > 0 && !prefs().getString("token_" + userId, "").isEmpty();
    }

    public static void linkForGifts(int account, Result result) {
        long userId = UserConfig.getInstance(account).getClientUserId();
        if (hasGiftSession(account)) {
            result.done(true);
            return;
        }
        if (userId <= 0 || busy(userId)) {
            result.done(false);
            return;
        }
        changing.put(userId, true);
        writes.execute(() -> {
            try {
                createLink(account, userId, false, -1, result);
            } catch (Exception e) {
                complete(account, userId, -1, false, result);
            }
        });
    }

    private static void createLink(int account, long userId, boolean publishAppearance, long generation, Result result) throws Exception {
        synchronized (intentLock) {
            if (UserConfig.getInstance(account).getClientUserId() != userId ||
                    publishAppearance && !canPublish(account, userId, generation)) {
                complete(account, userId, generation, false, result);
                return;
            }
            // Invalidate before any relink request can cause the service to
            // reissue a token, including if an earlier token-clear commit failed.
            if (!prefs().edit().remove(appearanceSessionKey(userId)).commit()) throw new IOException();
        }
        JSONObject body = new JSONObject().put("telegram_user_id", userId);
        JSONObject link = request("POST", "/v1/link/start", null, body, 0);
        String code = link.getString("code");
        String secret = link.getString("secret");
        if (!code.matches("[A-Za-z0-9_-]{1,64}") || secret.isEmpty()) throw new IOException();
        AndroidUtilities.runOnUIThread(() -> sendLinkCommand(account, userId, code, secret, publishAppearance, generation, result));
    }

    public interface GiftResult {
        void done(JSONObject data, String error);
    }

    public static void requestSealPreferences(int account, long after, GiftResult result) {
        requestForAccount(account, "/v1/seals/preferences?after=" + after + "&profile_limit=4" + "&name_visibility=1", null, false, result);
    }

    public static void requestSealShowcases(int account, long after, GiftResult result) {
        requestForAccount(account, "/v1/seals/showcases?after=" + after + "&orbit_limit=8", null, false, result);
    }

    public static void selectSealShowcase(int account, JSONObject body, GiftResult result) {
        requestForAccount(account, "/v1/seals/showcases/me?orbit_limit=8", body, true, result);
    }

    public static void selectSeal(int account, JSONObject body, GiftResult result) {
        requestForAccount(account, "/v1/seals/me", body, true, result);
    }

    public static void requestNewYearGrants(int account, long after, GiftResult result) {
        requestForAccount(account, "/v1/seals/new-year?after=" + after, null, false, result);
    }

    public static void claimNewYearGrant(int account, GiftResult result) {
        requestForAccount(account, "/v1/seals/new-year/claim", new JSONObject(), true, result);
    }

    public static void requestSealTransfers(int account, String action, JSONObject body, GiftResult result) {
        if (!(("proof".equals(action) || "inbox".equals(action)) && body == null)
                && !(("offer".equals(action) || "accept".equals(action) || "decline".equals(action) || "cancel".equals(action)) && body != null))
            throw new IllegalArgumentException("Invalid seal transfer operation");
        requestForAccount(account, "/v1/seals/transfers/" + action, body, !"proof".equals(action), result);
    }

    static void requestReactions(int account, long peer, JSONObject body, GiftResult result) {
        requestForAccount(account, "/v1/reactions/" + peer, body, true, result);
    }

    private static boolean sameRequestSession(int account, long userId, String token) {
        return UserConfig.getInstance(account).getClientUserId() == userId
                && token != null && !token.isEmpty() && token.equals(prefs().getString("token_" + userId, ""));
    }

    private static void requestForAccount(int account, String path, JSONObject body, boolean authenticated, GiftResult result) {
        long userId = UserConfig.getInstance(account).getClientUserId();
        String token = authenticated ? prefs().getString("token_" + userId, "") : null;
        if (authenticated && (userId <= 0 || token.isEmpty())) {
            result.done(null, "unauthorized");
            return;
        }
        ExecutorService executor = !authenticated && "/v1/seals/transfers/proof".equals(path)
                ? sealProofReads : !authenticated && path.startsWith("/v1/seals/showcases?")
                ? sealShowcaseReads : body == null ? reads : writes;
        executor.execute(() -> {
            JSONObject data = null;
            String error = null;
            try {
                if (authenticated && !sameRequestSession(account, userId, token)) {
                    // Local cancellation is not a service authentication failure.
                    AndroidUtilities.runOnUIThread(() -> result.done(null, "unauthorized"));
                    return;
                }
                try {
                    data = request(body == null ? "GET" : "POST", path, token, body, 0);
                } catch (IOException firstFailure) {
                    // Operation IDs let a retry recover an acknowledged write whose response was lost.
                    if (body == null || firstFailure instanceof HttpError) throw firstFailure;
                    if (authenticated && !sameRequestSession(account, userId, token)) {
                        AndroidUtilities.runOnUIThread(() -> result.done(null, "unauthorized"));
                        return;
                    }
                    data = request("POST", path, token, body, 0);
                }
            } catch (HttpError failure) {
                error = failure.getMessage();
                if (authenticated) clearUnauthorizedToken(userId, token, failure);
            } catch (Exception ignored) {
                error = "network";
            }
            JSONObject response = data;
            String failure = error;
            AndroidUtilities.runOnUIThread(() -> {
                if (authenticated && !sameRequestSession(account, userId, token)) result.done(null, "unauthorized");
                else result.done(response, failure);
            });
        });
    }

    private static void sendLinkCommand(int account, long userId, String code, String secret, boolean publishAppearance, long generation, Result result) {
        if (UserConfig.getInstance(account).getClientUserId() != userId ||
                publishAppearance && !canPublish(account, userId, generation)) {
            complete(account, userId, generation, false, result);
            return;
        }
        TLRPC.TL_contacts_resolveUsername resolve = new TLRPC.TL_contacts_resolveUsername();
        resolve.username = BOT;
        ConnectionsManager connection = ConnectionsManager.getInstance(account);
        connection.sendRequest(resolve, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (!(response instanceof TLRPC.TL_contacts_resolvedPeer resolved)
                    || UserConfig.getInstance(account).getClientUserId() != userId
                    || publishAppearance && !canPublish(account, userId, generation)) {
                complete(account, userId, generation, false, result);
                return;
            }
            MessagesController controller = MessagesController.getInstance(account);
            for (TLRPC.User bot : resolved.users) {
                if (!bot.bot || bot.id != BOT_ID) continue;
                controller.putUser(bot, false);
                // The webhook expects the code in message.text.
                TLRPC.TL_messages_sendMessage start = new TLRPC.TL_messages_sendMessage();
                start.peer = controller.getInputPeer(bot.id);
                start.message = "/start " + code;
                start.no_webpage = true;
                start.random_id = Utilities.random.nextLong();
                connection.sendRequest(start, (updates, startError) -> {
                    if (updates instanceof TLRPC.Updates accepted && startError == null) {
                        processLinkCommandUpdate(controller, bot.id, start.message, accepted);
                        AndroidUtilities.runOnUIThread(() -> finishLink(account, userId, secret, 0, publishAppearance, generation, result));
                    } else {
                        complete(account, userId, generation, false, result);
                    }
                });
                return;
            }
            complete(account, userId, generation, false, result);
        }));
    }

    private static void processLinkCommandUpdate(MessagesController controller, long botId, String command, TLRPC.Updates updates) {
        if (updates instanceof TLRPC.TL_updateShortSentMessage sent) {
            // A direct send can return only the assigned message ID and PTS.
            TLRPC.TL_updateShortMessage message = new TLRPC.TL_updateShortMessage();
            message.flags = sent.flags & (TLObject.FLAG_1 | TLObject.FLAG_7 | TLObject.FLAG_25);
            message.id = sent.id;
            message.user_id = botId;
            message.out = sent.out;
            message.message = command;
            message.date = sent.date;
            message.pts = sent.pts;
            message.pts_count = sent.pts_count;
            message.entities = sent.entities;
            message.ttl_period = sent.ttl_period;
            controller.processUpdates(message, false);
        } else {
            controller.processUpdates(updates, false);
        }
    }

    private static void finishLink(int account, long userId, String secret, int attempt,
                                   boolean publishAppearance, long generation, Result result) {
        TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
        if (user == null || user.id != userId || publishAppearance && !canPublish(account, userId, generation)) {
            complete(account, userId, generation, false, result);
            return;
        }
        JSONObject data = publishAppearance ? appearanceFor(user) : null;
        writes.execute(() -> {
            String token = "";
            try {
                if (UserConfig.getInstance(account).getClientUserId() != userId ||
                        publishAppearance && !canPublish(account, userId, generation)) {
                    complete(account, userId, generation, false, result);
                    return;
                }
                JSONObject body = new JSONObject().put("secret", secret);
                JSONObject response = request("POST", "/v1/link/finish", null, body, 409);
                if (response == null && attempt < 14) {
                    AndroidUtilities.runOnUIThread(() -> finishLink(account, userId, secret, attempt + 1,
                            publishAppearance, generation, result), 1800);
                    return;
                }
                if (response == null || UserConfig.getInstance(account).getClientUserId() != userId ||
                        publishAppearance && !canPublish(account, userId, generation)) throw new IOException();
                token = response.getString("token");
                if (token.isEmpty()) throw new IOException();
                synchronized (intentLock) {
                    // Even if a service reissues the same token, gift-only
                    // linking is never a new appearance review. Only the
                    // explicit appearance path below can bind this session.
                    if (!prefs().edit().putString("token_" + userId, token)
                            .remove(appearanceSessionKey(userId)).commit()) throw new IOException();
                }
                if (publishAppearance) publish(account, userId, true, token, data, generation, true, result);
                else complete(account, userId, generation, true, result);
            } catch (Exception e) {
                clearUnauthorizedToken(userId, token, e);
                complete(account, userId, generation, false, result);
            }
        });
    }

    private static void publish(int account, long userId, boolean enable, String token, JSONObject data,
                                long generation, boolean explicitLinkedAppearance, Result result) throws Exception {
        synchronized (intentLock) {
            AppearanceShareIntent state = intent(userId);
            if (UserConfig.getInstance(account).getClientUserId() != userId ||
                    (enable ? !canPublish(account, userId, generation) : !state.canRevoke(generation))) {
                complete(account, userId, generation, false, result);
                return;
            }
            if (token.isEmpty()) throw new IOException();
            // The request may reach the service even if its response is lost or the app is killed.
            if (enable) {
                if (!explicitLinkedAppearance && !hasAppearanceSession(userId, generation, token)) {
                    complete(account, userId, generation, false, result);
                    return;
                }
                if (!(explicitLinkedAppearance ? saveAppearanceSession(userId, state.beforePut(), token)
                        : saveIntent(userId, state.beforePut()))) throw new IOException();
            }
        }
        publishRequest(account, userId, enable, token, data, generation, result);
    }

    private static void publishRequest(int account, long userId, boolean enable, String token, JSONObject data,
                                       long generation, Result result) throws Exception {
        if (enable) synchronized (intentLock) {
            // Last admission, including changes while the durable intent was
            // committed. No request has started, so a stale activation must
            // not be retried with another session (or moved account slot).
            if (!canPublish(account, userId, generation) || !hasAppearanceSession(userId, generation, token)) {
                invalidateAppearanceSession(userId, generation);
                complete(account, userId, generation, false, result);
                return;
            }
        }
        JSONObject response = request(enable ? "PUT" : "DELETE", APPEARANCE, token, enable ? data : null, 0);
        if (!enable && (response == null || !response.optBoolean("ok"))) throw new IOException("Removal not acknowledged");
        boolean saved;
        synchronized (intentLock) {
            AppearanceShareIntent current = intent(userId);
            AppearanceShareIntent acknowledged = enable ? current.putAcknowledged(generation) : current.deleteAcknowledged(generation);
            saved = saveIntent(userId, acknowledged);
            SharedPreferences.Editor editor = prefs().edit();
            if (enable && response != null && response.optInt("appearance_version") >= 2) {
                editor.putString("appearance_" + userId, data.toString());
            } else {
                editor.remove("appearance_" + userId);
            }
            editor.apply();
        }
        if (!saved) AndroidUtilities.runOnUIThread(() -> invalidateAppearance(userId));
        complete(account, userId, generation, saved, result);
        if (enable) AndroidUtilities.runOnUIThread(() -> appearanceChanged(account));
    }

    private static void complete(int account, long userId, long generation, boolean success, Result result) {
        AndroidUtilities.runOnUIThread(() -> {
            changing.remove(userId);
            if (success) invalidateAppearance(userId);
            AppearanceShareIntent state;
            synchronized (intentLock) {
                state = intent(userId);
            }
            boolean sameAccount = UserConfig.getInstance(account).getClientUserId() == userId;
            result.done(success && sameAccount && (generation == -1 || state.generation() == generation));
            notifyStateChanged(userId);
            // An opt-out that arrived during a prior operation must not be lost. Do not retry
            // the same failed generation here; foreground or explicit retry will do so.
            if (sameAccount && hasGiftSession(account) && !busy(userId) &&
                    (generation >= 0 && state.generation() != generation || generation == -1 && success && state.pendingRevoke())) {
                if (state.pendingRevoke()) retryRevocation(account, ignored -> {});
                else if (generation >= 0 && state.pendingPublish() && NekoConfig.localPremium.Bool()) {
                    startAppearanceChange(account, true, false, ignored -> {});
                }
            }
        });
    }

    private static final class HttpError extends IOException {
        final int status;

        HttpError(int status, String error) {
            super(error);
            this.status = status;
        }
    }

    private static JSONObject request(String method, String path, String token, JSONObject body, int ignoredCode) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(BASE + path).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Accept", "application/json");
            if (token != null && !token.isEmpty()) connection.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                try (var stream = connection.getOutputStream()) {
                    stream.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = connection.getResponseCode();
            if (status == ignoredCode) return null;
            boolean success = status >= 200 && status < 300;
            if ("DELETE".equals(method) && status == HttpURLConnection.HTTP_NO_CONTENT) return new JSONObject().put("ok", true);
            try (InputStream input = success ? connection.getInputStream() : connection.getErrorStream();
                 ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                if (input == null) {
                    if (success && "DELETE".equals(method)) return new JSONObject().put("ok", true);
                    throw new HttpError(status, "http_" + status);
                }
                byte[] buffer = new byte[1024];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (bytes.size() + count > 65536) throw new IOException("Response too long");
                    bytes.write(buffer, 0, count);
                }
                String payload = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
                if (!success) {
                    String error = "http_" + status;
                    try { error = new JSONObject(payload).optString("error", error); } catch (Exception ignored) {}
                    throw new HttpError(status, error);
                }
                if ("DELETE".equals(method) && success && payload.trim().isEmpty()) return new JSONObject().put("ok", true);
                return new JSONObject(payload);
            }
        } finally {
            connection.disconnect();
        }
    }
}
