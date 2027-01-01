package app.exteraless.chats;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Pair;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.BubbleActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ChatAttachAlert;
import org.telegram.ui.Components.ChatAttachAlertPhotoLayout;
import org.telegram.ui.iv.ChatAttachAlertRichLayout;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.WeakHashMap;

public final class AttachMediaPicker {

    private static final int REQUEST_FIRST = 32000;
    private static final int REQUEST_LAST = 32699;
    private static int nextRequestCode = REQUEST_FIRST;
    private static int issuedRequests;
    private static final HashMap<Integer, PickerOrigin> pendingRequests = new HashMap<>();
    private static final WeakHashMap<ChatActivity, PickerOrigin> pendingResults = new WeakHashMap<>();

    private static final class PickerOrigin {
        final WeakReference<ChatActivity> fragment;
        final WeakReference<Activity> activity;
        final WeakReference<INavigationLayout> navigation;
        final int account;
        final UserConfig.AccountSession session;
        final long dialog, topic;

        PickerOrigin(ChatActivity chat) {
            fragment = new WeakReference<>(chat);
            activity = new WeakReference<>(chat.getParentActivity());
            navigation = new WeakReference<>(chat.getParentLayout());
            account = chat.getCurrentAccount();
            session = chat.getUserConfig().getAccountSession();
            dialog = chat.getDialogId();
            topic = chat.getTopicId();
        }

        ChatActivity currentFragment() {
            ChatActivity chat = fragment.get();
            Activity host = activity.get();
            INavigationLayout nav = navigation.get();
            if (!(host instanceof LaunchActivity || host instanceof BubbleActivity) || host.isFinishing() || host.isDestroyed()
                    || chat == null || chat.isFinished || chat.isRemovingFromStack() || !chat.isLastFragment()
                    || chat.getParentActivity() != host || nav == null || chat.getParentLayout() != nav
                    || nav.getView().getVisibility() != View.VISIBLE || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter
                    || chat.getCurrentAccount() != account || !chat.getUserConfig().matchesAccountSession(session)
                    || chat.getDialogId() != dialog || chat.getTopicId() != topic || isRichTarget(chat)) return null;
            return chat;
        }
    }

    private static boolean isPickerRequest(int code) {
        return code >= REQUEST_FIRST && code <= REQUEST_LAST;
    }

    private static int registerRequest(PickerOrigin origin) {
        ChatActivity chat = origin.currentFragment();
        if (chat == null || issuedRequests >= REQUEST_LAST - REQUEST_FIRST + 1) return -1;
        try {
            SharedPreferences prefs = chat.getParentActivity().getApplicationContext()
                    .getSharedPreferences("materialless_media_picker", Context.MODE_PRIVATE);
            if (issuedRequests == 0) {
                int saved = prefs.getInt("next_request", REQUEST_FIRST);
                nextRequestCode = isPickerRequest(saved) ? saved : REQUEST_FIRST;
            }
            int code = nextRequestCode;
            int next = code == REQUEST_LAST ? REQUEST_FIRST : code + 1;
            if (!prefs.edit().putInt("next_request", next).commit()) return -1;
            issuedRequests++;
            nextRequestCode = next;
            pendingRequests.values().removeIf(previous -> previous.fragment.get() == chat);
            pendingRequests.put(code, origin);
            pendingResults.put(chat, origin);
            return code;
        } catch (RuntimeException e) {
            FileLog.e(e);
            return -1;
        }
    }

    private static void retire(PickerOrigin origin) {
        ChatActivity chat = origin.fragment.get();
        if (chat != null && pendingResults.get(chat) == origin) pendingResults.remove(chat);
    }

    public static boolean dispatchActivityResult(Activity activity, int code, int resultCode, Intent data) {
        if (!isPickerRequest(code)) return false;
        PickerOrigin origin = pendingRequests.get(code);
        if (origin == null || origin.activity.get() != activity) return true;
        pendingRequests.remove(code);
        ChatActivity chat = origin.currentFragment();
        if (chat != null && pendingResults.get(chat) == origin && resultCode == Activity.RESULT_OK && data != null) {
            handlePickerResult(origin, chat, data);
        } else {
            retire(origin);
        }
        return true;
    }

    public static void onActivityDestroyed(Activity activity) {
        pendingRequests.values().removeIf(origin -> origin.activity.get() == activity || origin.activity.get() == null);
        pendingResults.values().removeIf(origin -> origin.activity.get() == activity || origin.activity.get() == null);
    }

    private AttachMediaPicker() {
    }

    public static boolean launchPicker(ChatAttachAlert alert) {
        if (!(alert.baseFragment instanceof ChatActivity chat) || isRichTarget(chat)) {
            return false;
        }
        PickerOrigin origin = new PickerOrigin(chat);
        int requestCode = -1;
        try {
            final Intent videoPickerIntent = new Intent(Intent.ACTION_GET_CONTENT);
            videoPickerIntent.setType("video/*");
            videoPickerIntent.putExtra(MediaStore.EXTRA_SIZE_LIMIT, FileLoader.DEFAULT_MAX_FILE_SIZE);
            videoPickerIntent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);

            final Intent photoPickerIntent = new Intent(Intent.ACTION_PICK);
            photoPickerIntent.setType("image/*");
            photoPickerIntent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);

            final Intent chooserIntent = Intent.createChooser(photoPickerIntent, null);
            final ArrayList<Intent> extraIntents = new ArrayList<>();
            if (Build.VERSION.SDK_INT >= 33) {
                final Intent systemPickerIntent = new Intent(MediaStore.ACTION_PICK_IMAGES);
                final int limit = MediaStore.getPickImagesMaxLimit();
                final int max = alert.maxSelectedPhotos;
                if (max < 0 || max > 1) {
                    systemPickerIntent.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, max >= 2 && max <= limit ? max : limit);
                }
                extraIntents.add(systemPickerIntent);
            }
            extraIntents.add(videoPickerIntent);
            chooserIntent.putExtra(Intent.EXTRA_INITIAL_INTENTS, extraIntents.toArray(new Intent[0]));
            requestCode = registerRequest(origin);
            if (requestCode < 0) return false;
            alert.baseFragment.startActivityForResult(chooserIntent, requestCode);
        } catch (Exception e) {
            pendingRequests.remove(requestCode);
            retire(origin);
            FileLog.e(e);
            return false;
        }
        alert.dismiss(true);
        return true;
    }

    private static boolean isRichTarget(ChatActivity fragment) {
        return fragment.chatAttachAlert != null
                && fragment.chatAttachAlert.getCurrentAttachLayout() instanceof ChatAttachAlertRichLayout;
    }

    private static void handlePickerResult(PickerOrigin origin, ChatActivity fragment, Intent data) {
        final ArrayList<Uri> uris = new ArrayList<>();
        final ClipData clipData = data.getClipData();
        if (clipData != null) {
            for (int i = 0; i < clipData.getItemCount(); i++) {
                final Uri uri = clipData.getItemAt(i).getUri();
                if (uri != null) {
                    uris.add(uri);
                }
            }
        }
        if (uris.isEmpty() && data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty()) {
            retire(origin);
            BulletinFactory.of(fragment).createErrorBulletin(LocaleController.getString(R.string.UnsupportedAttachment)).show();
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            final ArrayList<MediaController.PhotoEntry> entries = new ArrayList<>();
            for (Uri uri : uris) {
                try {
                    final MediaController.PhotoEntry entry = buildEntry(uri);
                    if (entry != null) {
                        entries.add(entry);
                    }
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
            AndroidUtilities.runOnUIThread(() -> {
                boolean current = pendingResults.get(fragment) == origin && origin.currentFragment() == fragment;
                retire(origin);
                if (!current) {
                    discardEntries(entries);
                    return;
                }
                presentEntries(fragment, entries);
            });
        });
    }

    private static void discardEntries(List<MediaController.PhotoEntry> entries) {
        for (MediaController.PhotoEntry entry : entries) {
            if (!entry.canDeleteAfter) continue;
            if (entry.path != null) new File(entry.path).delete();
            if (entry.thumbPath != null) new File(entry.thumbPath).delete();
        }
    }

    private static MediaController.PhotoEntry buildEntry(Uri uri) {
        String mime = ApplicationLoader.applicationContext.getContentResolver().getType(uri);
        if (mime == null) {
            mime = "";
        }
        final boolean isVideo = mime.startsWith("video/");
        final String ext;
        if (isVideo) {
            ext = "mp4";
        } else if ("image/png".equals(mime)) {
            ext = "png";
        } else if ("image/webp".equals(mime)) {
            ext = "webp";
        } else if ("image/gif".equals(mime)) {
            ext = "gif";
        } else {
            ext = "jpg";
        }
        final String path = MediaController.copyFileToCache(uri, ext, isVideo ? FileLoader.DEFAULT_MAX_FILE_SIZE : -1L);
        if (path == null) {
            return null;
        }
        MediaController.PhotoEntry entry = null;
        try {
            entry = isVideo ? buildVideoEntry(path) : buildPhotoEntry(path);
            return entry;
        } finally {
            if (entry == null) new File(path).delete();
        }
    }

    private static MediaController.PhotoEntry buildPhotoEntry(String path) {
        final Pair<Integer, Integer> orientation = AndroidUtilities.getImageOrientation(path);
        int width = 0;
        int height = 0;
        try {
            final BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, options);
            width = options.outWidth;
            height = options.outHeight;
        } catch (Exception ignore) {
        }
        final MediaController.PhotoEntry entry = new MediaController.PhotoEntry(0, 0, 0L, path, orientation.first, false, width, height, 0L).setOrientation(orientation);
        entry.canDeleteAfter = true;
        return entry;
    }

    private static MediaController.PhotoEntry buildVideoEntry(String path) {
        int duration = 0;
        MediaMetadataRetriever retriever = null;
        try {
            retriever = new MediaMetadataRetriever();
            retriever.setDataSource(path);
            final String value = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (value != null) {
                duration = (int) Math.ceil(Long.parseLong(value) / 1000.0);
            }
        } catch (Exception e) {
            FileLog.e(e);
        } finally {
            if (retriever != null) {
                try {
                    retriever.release();
                } catch (Exception e) {
                    FileLog.e(e);
                }
            }
        }
        final Bitmap bitmap = SendMessagesHelper.createVideoThumbnail(path, MediaStore.Video.Thumbnails.MINI_KIND);
        if (bitmap == null) {
            new File(path).delete();
            return null;
        }
        File cacheFile = null;
        boolean keepThumb = false;
        try {
            boolean thumbWritten = false;
            File directory = FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE);
            if (directory != null) {
                final String fileName = Integer.MIN_VALUE + "_" + SharedConfig.getLastLocalId() + ".jpg";
                cacheFile = new File(directory, fileName);
                try (FileOutputStream stream = new FileOutputStream(cacheFile)) {
                    thumbWritten = bitmap.compress(Bitmap.CompressFormat.JPEG, 55, stream);
                } catch (Throwable e) {
                    thumbWritten = false;
                    FileLog.e(e);
                }
                SharedConfig.saveConfig();
            }
            final MediaController.PhotoEntry entry = new MediaController.PhotoEntry(0, 0, 0L, path, 0, true, bitmap.getWidth(), bitmap.getHeight(), 0L);
            entry.duration = duration;
            entry.thumbPath = thumbWritten ? cacheFile.getAbsolutePath() : null;
            entry.canDeleteAfter = true;
            keepThumb = thumbWritten;
            return entry;
        } finally {
            if (!keepThumb && cacheFile != null) cacheFile.delete();
            if (!bitmap.isRecycled()) bitmap.recycle();
        }
    }

    private static void presentEntries(ChatActivity fragment, List<MediaController.PhotoEntry> entries) {
        if (fragment.getParentActivity() == null) {
            discardEntries(entries);
            return;
        }
        if (entries.isEmpty()) {
            BulletinFactory.of(fragment).createErrorBulletin(LocaleController.getString(R.string.UnsupportedAttachment)).show();
            return;
        }
        fragment.createChatAttachView();
        final ChatAttachAlert alert = fragment.chatAttachAlert;
        if (alert == null) {
            discardEntries(entries);
            return;
        }
        final ChatAttachAlertPhotoLayout layout = alert.getPhotoLayout();
        List<MediaController.PhotoEntry> trimmed = entries;
        if (alert.maxSelectedPhotos >= 0 && alert.maxSelectedPhotos < entries.size()) {
            discardEntries(entries.subList(alert.maxSelectedPhotos, entries.size()));
            trimmed = entries.subList(0, alert.maxSelectedPhotos);
        }
        if (trimmed.isEmpty()) {
            return;
        }
        for (MediaController.PhotoEntry entry : trimmed) {
            entry.imageId = ChatAttachAlertPhotoLayout.lastImageId--;
        }
        ChatAttachAlertPhotoLayout.mediaFromExternalCamera = true;
        ChatAttachAlertPhotoLayout.openIndex = ChatAttachAlertPhotoLayout.cameraPhotos.size();
        for (int i = 0; i < trimmed.size() - 1; i++) {
            final MediaController.PhotoEntry entry = trimmed.get(i);
            ChatAttachAlertPhotoLayout.cameraPhotos.add(entry);
            ChatAttachAlertPhotoLayout.selectedPhotos.put(entry.imageId, entry);
            ChatAttachAlertPhotoLayout.selectedPhotosOrder.add(entry.imageId);
        }
        layout.openPhotoViewer(trimmed.get(trimmed.size() - 1), false, true);
    }
}
