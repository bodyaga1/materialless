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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import tw.nekomimi.nekogram.NekoConfig;
import xyz.nextalone.nagram.helper.LocalEmojiStatusData;
import xyz.nextalone.nagram.helper.LocalPeerColorHelper;
import xyz.nextalone.nagram.helper.LocalPremiumStatusHelper;

public final class SharedLocalPremium {
    private static final String BASE = "https://materialless.bonanalama.workers.dev";
    private static final String BOT = "materiallesspremiumbot";
    private static final long BOT_ID = 9270811972L;
    private static final String APPEARANCE = "/v1/me/appearance";
    private static final long CACHE_MS = 5 * 60_000L;

    private static final ExecutorService writes = Executors.newSingleThreadExecutor();
    private static final ExecutorService reads = Executors.newFixedThreadPool(2);
    // Profile and subscription state below is accessed on the UI thread.
    private static final HashMap<Long, Boolean> changing = new HashMap<>();
    private static final LinkedHashMap<Long, CachedProfile> profiles = new LinkedHashMap<>(32, .75f, true);
    private static final HashMap<Long, LinkedHashSet<Runnable>> loading = new HashMap<>();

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
        private final long statusDocumentId;
        private final int statusUntil;

        Appearance(JSONObject data) {
            int value = data.optInt("profile_color_id", -1);
            color = value >= 0 && value <= 255 ? value : null;
            emoji = readDocumentId(data, "profile_emoji_id");
            icon = data.optInt("show_premium_icon") == 1;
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
        long documentId;
        if (LocalPremiumStatusHelper.isLocalUser(user.id)) {
            Long local = LocalPremiumStatusHelper.getDocumentId(user);
            boolean hidden = hideNameDecoration(user.id);
            // The status selected on this device is also cached in User.emoji_status.
            if (serverStatus != 0 && (user.premium || !hidden || local == null || serverStatus != local)) {
                return user.emoji_status;
            }
            documentId = !hidden && local != null ? local : 0;
        } else {
            if (serverStatus != 0) return user.emoji_status;
            Appearance shared = appearance(user.id);
            documentId = shared != null && shared.icon ? shared.activeStatusDocumentId() : 0;
        }
        if (documentId == 0) return null;
        TLRPC.TL_emojiStatus status = new TLRPC.TL_emojiStatus();
        status.document_id = documentId;
        return status;
    }

    public static boolean showNameStar(TLRPC.User user) {
        if (user == null || MessagesController.isSupportUser(user)) return false;
        if (user.premium) return true;
        if (LocalPremiumStatusHelper.isLocalUser(user.id)) {
            return NekoConfig.localPremium.Bool() && !hideNameDecoration(user.id);
        }
        Appearance shared = appearance(user.id);
        return shared != null && shared.icon;
    }

    public static void loadNameDecoration(TLRPC.User user, Runnable callback) {
        if (user != null && !user.bot && !UserObject.isDeleted(user)
                && !MessagesController.isSupportUser(user) && !LocalPremiumStatusHelper.isLocalUser(user.id)) {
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

    private static final class CachedProfile {
        final Appearance appearance;
        final long expires;

        CachedProfile(Appearance appearance, long ttl) {
            this.appearance = appearance;
            expires = SystemClock.elapsedRealtime() + ttl;
        }
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("materialless_local_premium", Context.MODE_PRIVATE);
    }

    public static boolean enabled(long userId) {
        return prefs().getBoolean("published_" + userId, false);
    }

    public static boolean busy(long userId) {
        return changing.containsKey(userId);
    }

    public static Appearance appearance(long userId) {
        CachedProfile profile = profiles.get(userId);
        return profile == null ? null : profile.appearance;
    }

    public static void load(long userId, Runnable callback) {
        if (userId <= 0 || userId == BOT_ID) return;
        CachedProfile cached = profiles.get(userId);
        if (cached != null && cached.expires > SystemClock.elapsedRealtime()) return;
        LinkedHashSet<Runnable> waiting = loading.get(userId);
        if (waiting != null) {
            waiting.add(callback);
            return;
        }
        waiting = new LinkedHashSet<>();
        waiting.add(callback);
        loading.put(userId, waiting);
        reads.execute(() -> {
            try {
                JSONObject data = request("GET", "/v1/profiles/" + userId, null, null, 404);
                CachedProfile result = new CachedProfile(data == null ? null : new Appearance(data), CACHE_MS);
                AndroidUtilities.runOnUIThread(() -> {
                    cacheProfile(userId, result);
                    LinkedHashSet<Runnable> listeners = loading.remove(userId);
                    if (result.appearance != null || cached != null && cached.appearance != null) {
                        for (Runnable listener : listeners) listener.run();
                    }
                });
            } catch (Exception e) {
                AndroidUtilities.runOnUIThread(() -> {
                    loading.remove(userId);
                    cacheProfile(userId, new CachedProfile(cached == null ? null : cached.appearance, 30_000));
                });
            }
        });
    }

    private static void cacheProfile(long userId, CachedProfile profile) {
        profiles.put(userId, profile);
        if (profiles.size() > 256) profiles.remove(profiles.keySet().iterator().next());
    }

    public static void activate(int account, Result result) {
        long userId = UserConfig.getInstance(account).getClientUserId();
        if (userId <= 0 || !NekoConfig.localPremium.Bool()) {
            result.done(false);
            return;
        }
        prefs().edit().putBoolean("pending_publish_" + userId, true).apply();
        setEnabled(account, true, result);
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

    public static void setEnabled(int account, boolean enable, Result result) {
        TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
        if (user == null || (enable && !NekoConfig.localPremium.Bool()) || busy(user.id)) {
            result.done(false);
            return;
        }
        long userId = user.id;
        changing.put(userId, enable);
        JSONObject data = appearanceFor(user);
        writes.execute(() -> {
            String token = prefs().getString("token_" + userId, "");
            try {
                if (enable && token.isEmpty()) {
                    createLink(account, userId, true, result);
                } else {
                    publish(account, userId, enable, token, data, result);
                }
            } catch (Exception e) {
                if (e instanceof HttpError failure && failure.status == 401 &&
                        token.equals(prefs().getString("token_" + userId, ""))) {
                    prefs().edit().remove("token_" + userId).apply();
                }
                complete(userId, false, result);
            }
        });
    }

    public static void appearanceChanged(int account) {
        TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
        if (user == null || !enabled(user.id) || !NekoConfig.localPremium.Bool()) return;
        JSONObject data = appearanceFor(user);
        writes.execute(() -> {
            if (!enabled(user.id) || !NekoConfig.localPremium.Bool()
                    || UserConfig.getInstance(account).getClientUserId() != user.id) return;
            try {
                String snapshot = data.toString();
                if (snapshot.equals(prefs().getString("appearance_" + user.id, ""))) return;
                JSONObject response = request("PUT", APPEARANCE, prefs().getString("token_" + user.id, ""), data, 0);
                if (response.optInt("appearance_version") >= 2) {
                    prefs().edit().putString("appearance_" + user.id, snapshot).apply();
                }
            } catch (Exception e) {
                // Foreground sync retries an appearance that has not been published.
            }
        });
    }

    public static void resumeSync(int currentAccount) {
        if (NekoConfig.localPremium.Bool()) {
            long userId = UserConfig.getInstance(currentAccount).getClientUserId();
            if (hasGiftSession(currentAccount) && prefs().getBoolean("pending_publish_" + userId, false) && !busy(userId)) {
                activate(currentAccount, ignored -> {});
            } else {
                appearanceChanged(currentAccount);
            }
        } else {
            revokeWhenLocalPremiumDisabled();
        }
    }

    public static void revokeWhenLocalPremiumDisabled() {
        if (NekoConfig.localPremium.Bool()) return;
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            long userId = UserConfig.getInstance(account).getClientUserId();
            if (userId != 0 && prefs().getBoolean("pending_publish_" + userId, false)) {
                prefs().edit().remove("pending_publish_" + userId).apply();
            }
            if (userId != 0 && enabled(userId) && !busy(userId)) {
                setEnabled(account, false, ignored -> {});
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
                createLink(account, userId, false, result);
            } catch (Exception e) {
                complete(userId, false, result);
            }
        });
    }

    private static void createLink(int account, long userId, boolean publishAppearance, Result result) throws Exception {
        JSONObject body = new JSONObject().put("telegram_user_id", userId);
        JSONObject link = request("POST", "/v1/link/start", null, body, 0);
        String code = link.getString("code");
        String secret = link.getString("secret");
        if (!code.matches("[A-Za-z0-9_-]{1,64}") || secret.isEmpty()) throw new IOException();
        AndroidUtilities.runOnUIThread(() -> sendLinkCommand(account, userId, code, secret, publishAppearance, result));
    }

    public interface GiftResult {
        void done(JSONObject data, String error);
    }

    public static void requestGifts(int account, String path, JSONObject body, boolean authenticated, GiftResult result) {
        if (!path.startsWith("/v1/gifts/")) throw new IllegalArgumentException("Invalid gift path");
        requestForAccount(account, path, body, authenticated, result);
    }

    static void requestReactions(int account, long peer, JSONObject body, GiftResult result) {
        requestForAccount(account, "/v1/reactions/" + peer, body, true, result);
    }

    private static void requestForAccount(int account, String path, JSONObject body, boolean authenticated, GiftResult result) {
        long userId = UserConfig.getInstance(account).getClientUserId();
        String token = authenticated ? prefs().getString("token_" + userId, "") : null;
        if (authenticated && (userId <= 0 || token.isEmpty())) {
            result.done(null, "unauthorized");
            return;
        }
        (body == null ? reads : writes).execute(() -> {
            JSONObject data = null;
            String error = null;
            try {
                if (authenticated && UserConfig.getInstance(account).getClientUserId() != userId) {
                    throw new HttpError(401, "unauthorized");
                }
                try {
                    data = request(body == null ? "GET" : "POST", path, token, body, 0);
                } catch (IOException firstFailure) {
                    // Operation IDs let a retry recover an acknowledged write whose response was lost.
                    if (body == null || firstFailure instanceof HttpError) throw firstFailure;
                    data = request("POST", path, token, body, 0);
                }
            } catch (HttpError failure) {
                error = failure.getMessage();
                if (authenticated && failure.status == 401) {
                    SharedPreferences preferences = prefs();
                    if (token.equals(preferences.getString("token_" + userId, ""))) {
                        preferences.edit().remove("token_" + userId).apply();
                    }
                }
            } catch (Exception ignored) {
                error = "network";
            }
            JSONObject response = data;
            String failure = error;
            AndroidUtilities.runOnUIThread(() -> result.done(response, failure));
        });
    }

    private static void sendLinkCommand(int account, long userId, String code, String secret, boolean publishAppearance, Result result) {
        if (UserConfig.getInstance(account).getClientUserId() != userId) {
            complete(userId, false, result);
            return;
        }
        TLRPC.TL_contacts_resolveUsername resolve = new TLRPC.TL_contacts_resolveUsername();
        resolve.username = BOT;
        ConnectionsManager connection = ConnectionsManager.getInstance(account);
        connection.sendRequest(resolve, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (!(response instanceof TLRPC.TL_contacts_resolvedPeer resolved)
                    || UserConfig.getInstance(account).getClientUserId() != userId
                    || publishAppearance && !NekoConfig.localPremium.Bool()) {
                complete(userId, false, result);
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
                        AndroidUtilities.runOnUIThread(() -> finishLink(account, userId, secret, 0, publishAppearance, result));
                    } else {
                        complete(userId, false, result);
                    }
                });
                return;
            }
            complete(userId, false, result);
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

    private static void finishLink(int account, long userId, String secret, int attempt, boolean publishAppearance, Result result) {
        TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
        if (user == null || user.id != userId || publishAppearance && !NekoConfig.localPremium.Bool()) {
            complete(userId, false, result);
            return;
        }
        JSONObject data = publishAppearance ? appearanceFor(user) : null;
        writes.execute(() -> {
            try {
                JSONObject body = new JSONObject().put("secret", secret);
                JSONObject response = request("POST", "/v1/link/finish", null, body, 409);
                if (response == null && attempt < 14) {
                    AndroidUtilities.runOnUIThread(() -> finishLink(account, userId, secret, attempt + 1, publishAppearance, result), 1800);
                    return;
                }
                if (response == null) throw new IOException();
                String token = response.getString("token");
                prefs().edit().putString("token_" + userId, token).apply();
                if (publishAppearance) publish(account, userId, true, token, data, result);
                else complete(userId, true, result);
            } catch (Exception e) {
                complete(userId, false, result);
            }
        });
    }

    private static void publish(int account, long userId, boolean enable, String token, JSONObject data, Result result) throws Exception {
        if (enable && (UserConfig.getInstance(account).getClientUserId() != userId || !NekoConfig.localPremium.Bool())) {
            complete(userId, false, result);
            return;
        }
        JSONObject response = null;
        if (!token.isEmpty()) {
            response = request(enable ? "PUT" : "DELETE", APPEARANCE, token, enable ? data : null, 0);
        } else if (enable || enabled(userId)) {
            throw new IOException();
        }
        SharedPreferences.Editor editor = prefs().edit().putBoolean("published_" + userId, enable)
                .remove("pending_publish_" + userId);
        if (enable && response != null && response.optInt("appearance_version") >= 2) {
            editor.putString("appearance_" + userId, data.toString());
        } else {
            editor.remove("appearance_" + userId);
        }
        editor.apply();
        complete(userId, true, result);
        if (enable) AndroidUtilities.runOnUIThread(() -> appearanceChanged(account));
        if (enable && !NekoConfig.localPremium.Bool()) {
            AndroidUtilities.runOnUIThread(SharedLocalPremium::revokeWhenLocalPremiumDisabled);
        }
    }

    private static void complete(long userId, boolean success, Result result) {
        AndroidUtilities.runOnUIThread(() -> {
            changing.remove(userId);
            if (success) profiles.remove(userId);
            result.done(success);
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
            try (InputStream input = success ? connection.getInputStream() : connection.getErrorStream();
                 ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                if (input == null) throw new HttpError(status, "http_" + status);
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
                return new JSONObject(payload);
            }
        } finally {
            connection.disconnect();
        }
    }
}
