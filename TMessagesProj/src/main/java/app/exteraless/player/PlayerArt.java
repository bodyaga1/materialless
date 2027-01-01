package app.exteraless.player;

import android.graphics.Bitmap;
import android.text.TextUtils;
import android.util.LruCache;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.audioinfo.AudioInfo;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.HashMap;

public final class PlayerArt {

    public interface SeedCallback {
        void onSeed(int seed);
    }

    private static final int SMALL_THUMB_SIZE = 360;
    private static final int FULL_THUMB_SIZE = 1280;
    private static final int MIN_ARTWORK_SIZE = 640;

    private static final LruCache<String, Integer> seeds = new LruCache<>(64);
    private static final HashMap<String, ArrayList<SeedCallback>> pending = new HashMap<>();

    private PlayerArt() {
    }

    // Playback is global. Switching accounts can start a new track without resetting the old one.
    static void observePlayback(NotificationCenter.NotificationCenterDelegate delegate, boolean attach) {
        for (int i = 0; i < UserConfig.MAX_ACCOUNT_COUNT; i++) {
            NotificationCenter nc = NotificationCenter.getInstance(i);
            if (attach) {
                nc.addObserver(delegate, NotificationCenter.messagePlayingDidStart);
                nc.addObserver(delegate, NotificationCenter.messagePlayingPlayStateChanged);
            } else {
                nc.removeObserver(delegate, NotificationCenter.messagePlayingDidStart);
                nc.removeObserver(delegate, NotificationCenter.messagePlayingPlayStateChanged);
            }
        }
    }

    public static String key(MessageObject messageObject) {
        if (messageObject == null) {
            return null;
        }
        TLRPC.Document document = messageObject.getDocument();
        String scope = messageObject.currentAccount + ":";
        if (document != null && document.id != 0) {
            return scope + "d" + document.id;
        }
        return scope + "m" + messageObject.getDialogId() + "_" + messageObject.getId() + "_" + messageObject.eventId;
    }

    public static Integer cachedSeed(MessageObject messageObject) {
        String key = key(messageObject);
        return key == null ? null : seeds.get(key);
    }

    public static boolean isPlaying(MessageObject messageObject) {
        MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        return playing != null && messageObject != null && TextUtils.equals(key(playing), key(messageObject));
    }

    public static Bitmap fileCover(MessageObject messageObject) {
        if (messageObject != null && messageObject.audioCover != null) {
            return messageObject.audioCover;
        }
        if (!isPlaying(messageObject)) {
            return null;
        }
        AudioInfo info = MediaController.getInstance().getAudioInfo();
        return info != null ? info.getCover() : null;
    }

    private static TLRPC.PhotoSize documentThumb(MessageObject messageObject, int size) {
        TLRPC.Document document = messageObject.getDocument();
        TLRPC.PhotoSize thumb = document != null ? FileLoader.getClosestPhotoSizeWithSize(document.thumbs, size) : null;
        return thumb instanceof TLRPC.TL_photoSize || thumb instanceof TLRPC.TL_photoSizeProgressive ? thumb : null;
    }

    public static boolean permitsExternalMetadata(MessageObject message) {
        return message != null && message.messageOwner != null
                && !org.telegram.messenger.DialogObject.isEncryptedDialog(message.getDialogId())
                && !message.isSecret() && !message.isSecretMedia() && !message.isVoiceOnce() && !message.isRoundOnce()
                && !PlayerActions.noForwards(message);
    }

    public static boolean permitsOnlineArtwork(MessageObject message) {
        app.exteraless.appearance.AppearanceConfig.ensureLoaded();
        return app.exteraless.appearance.AppearanceConfig.playerOnlineArtwork.Bool() && permitsExternalMetadata(message);
    }

    static boolean needsArtwork(MessageObject messageObject) {
        if (messageObject == null || messageObject.isVoice() || messageObject.isRoundVideo()) {
            return false;
        }
        Bitmap cover = fileCover(messageObject);
        if (cover != null) {
            return Math.max(cover.getWidth(), cover.getHeight()) < MIN_ARTWORK_SIZE;
        }
        TLRPC.PhotoSize thumb = documentThumb(messageObject, FULL_THUMB_SIZE);
        return thumb == null || Math.max(thumb.w, thumb.h) < MIN_ARTWORK_SIZE;
    }

    public static ImageLocation thumbLocation(MessageObject messageObject) {
        TLRPC.PhotoSize thumb = documentThumb(messageObject, SMALL_THUMB_SIZE);
        if (thumb != null) {
            return ImageLocation.getForDocument(thumb, messageObject.getDocument());
        }
        String small = messageObject.getArtworkUrl(true);
        if (small != null) {
            return ImageLocation.getForPath(small);
        }
        return null;
    }

    public static ImageLocation fullLocation(MessageObject messageObject) {
        TLRPC.PhotoSize thumb = documentThumb(messageObject, FULL_THUMB_SIZE);
        if (thumb != null) {
            return ImageLocation.getForDocument(thumb, messageObject.getDocument());
        }
        String url = messageObject.getArtworkUrl(false);
        return TextUtils.isEmpty(url) ? null : ImageLocation.getForPath(url);
    }

    public static void requestSeed(MessageObject messageObject, Bitmap bitmap, int fallback, SeedCallback callback) {
        String key = key(messageObject);
        if (key == null) {
            return;
        }
        Integer cached = seeds.get(key);
        if (cached != null) {
            notifySeed(callback, cached);
            return;
        }
        ArrayList<SeedCallback> waiting = pending.get(key);
        if (waiting != null) {
            waiting.add(callback);
            return;
        }
        Bitmap sample = PlayerColors.sample(bitmap);
        if (sample == null) {
            return;
        }
        waiting = new ArrayList<>();
        waiting.add(callback);
        pending.put(key, waiting);
        Utilities.globalQueue.postRunnable(() -> {
            final int seed;
            try {
                seed = PlayerColors.seedFromSample(sample, fallback);
            } finally {
                if (!sample.isRecycled()) sample.recycle();
            }
            AndroidUtilities.runOnUIThread(() -> {
                seeds.put(key, seed);
                ArrayList<SeedCallback> callbacks = pending.remove(key);
                if (callbacks != null) {
                    for (int i = callbacks.size() - 1; i >= 0; i--) notifySeed(callbacks.get(i), seed);
                }
            });
        });
    }

    private static void notifySeed(SeedCallback callback, int seed) {
        try {
            callback.onSeed(seed);
        } catch (RuntimeException e) {
            FileLog.e(e);
        }
    }

}
