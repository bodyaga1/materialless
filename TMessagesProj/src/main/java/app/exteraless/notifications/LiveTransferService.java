/*
 * Based on exteraGram for Android, Copyright @exteraGram, 2022-2026.
 * https://github.com/exteraSquad/exteraGram
 * GNU GPL v.3 or later, additional terms in ADDITIONAL_TERMS.exteragram.md.
 */
package app.exteraless.notifications;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.os.SystemClock;
import android.text.TextUtils;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.ForegroundDetector;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;

/** Only explicitly requested document transfers, never media prefetch or secret/ephemeral messages. */
@RequiresApi(36)
public final class LiveTransferService extends Service {
    private static final String CHANNEL = "materialless_live_transfers";
    private static final int ID = 43;
    private static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
    private static Session session;
    private boolean foreground;

    public static void download(int account, String path, TLRPC.Document document, MessageObject message) {
        track(account, path, document, message, false);
    }

    public static void upload(int account, MessageObject message) {
        if (!LiveUpdates.enabled() || message == null || message.messageOwner == null ||
                (message.type != MessageObject.TYPE_FILE && message.type != MessageObject.TYPE_MUSIC &&
                        (message.type != MessageObject.TYPE_VIDEO || message.videoEditedInfo != null && message.videoEditedInfo.needConvert()))) {
            return;
        }
        track(account, message.messageOwner.attachPath, message.getDocument(), message, true);
    }

    private static void track(int account, String path, TLRPC.Document document, MessageObject message, boolean upload) {
        if (!LiveUpdates.enabled() || account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT ||
                message == null || message.currentAccount != account || TextUtils.isEmpty(path) || document == null ||
                DialogObject.isEncryptedDialog(message.getDialogId()) || message.isSecretMedia() || message.isEphemeral()) {
            return;
        }
        final long size = document.size > 0 ? document.size : message.getSize();
        final long owner = UserConfig.getInstance(account).getClientUserId();
        if (size <= 0 || owner == 0) {
            return;
        }
        final FileLoader loader = FileLoader.getInstance(account);
        // Enqueue behind the actual upload/download registration on FileLoader's queue.
        loader.getFileLoaderQueue().postRunnable(() -> {
            final Object operation = loader.liveTransferOperation(path, upload);
            if (operation == null) {
                return;
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (!LiveUpdates.enabled() || owner != UserConfig.getInstance(account).getClientUserId() ||
                        loader.liveTransferOperation(path, upload) != operation) {
                    return;
                }
                if (session == null) {
                    session = new Session();
                }
                session.add(new Transfer(account, owner, path, document, message, upload, operation, size));
            });
        });
    }

    static void onPreferenceChanged() {
        if (session != null && !LiveUpdates.enabled()) {
            session.finish();
        }
    }

    private static final class Transfer {
        final int account;
        final long owner;
        final String path;
        final TLRPC.Document document;
        final MessageObject message;
        final boolean upload;
        final Object operation;
        long bytes;
        long size;

        Transfer(int account, long owner, String path, TLRPC.Document document, MessageObject message, boolean upload, Object operation, long size) {
            this.account = account;
            this.owner = owner;
            this.path = path;
            this.document = document;
            this.message = message;
            this.upload = upload;
            this.operation = operation;
            this.size = size;
        }

        boolean active() {
            return UserConfig.getInstance(account).getClientUserId() == owner &&
                    FileLoader.getInstance(account).liveTransferOperation(path, upload) == operation;
        }
    }

    private static final class Session implements NotificationCenter.NotificationCenterDelegate, ForegroundDetector.Listener {
        final ArrayList<Transfer> items = new ArrayList<>();
        final boolean[] observing = new boolean[UserConfig.MAX_ACCOUNT_COUNT];
        final int[] events = {NotificationCenter.fileLoadProgressChanged, NotificationCenter.fileUploadProgressChanged,
                NotificationCenter.fileLoaded, NotificationCenter.fileLoadFailed, NotificationCenter.fileUploaded,
                NotificationCenter.fileUploadFailed};
        final Runnable refresh = this::refresh;
        LiveTransferService service;
        long revision = SystemClock.elapsedRealtimeNanos();
        long lastBytes, lastTime;
        boolean starting;

        Session() {
            ForegroundDetector.getInstance().addListener(this);
            AndroidUtilities.runOnUIThread(refresh, 2000);
        }

        void add(Transfer item) {
            prune();
            for (Transfer existing : items) {
                if (existing.account == item.account && existing.operation == item.operation) {
                    return;
                }
            }
            if (!observing[item.account]) {
                observing[item.account] = true;
                for (int event : events) NotificationCenter.getInstance(item.account).addObserver(this, event);
            }
            items.add(item);
            revision++;
            lastTime = 0;
        }

        void prune() {
            if (items.removeIf(item -> !item.active())) {
                revision++;
                lastTime = 0;
            }
        }

        @Override
        public void didReceivedNotification(int id, int account, Object... args) {
            if (session != this) return;
            boolean upload = id == NotificationCenter.fileUploadProgressChanged;
            if ((upload || id == NotificationCenter.fileLoadProgressChanged) && args.length >= 3 &&
                    args[0] instanceof String && args[1] instanceof Number && args[2] instanceof Number &&
                    (!upload || args.length >= 4 && Boolean.FALSE.equals(args[3]))) {
                for (Transfer item : items) {
                    if (item.account == account && item.upload == upload && item.path.equals(args[0]) && item.active()) {
                        long total = ((Number) args[2]).longValue();
                        if (total > 0) {
                            item.size = total;
                            item.bytes = Math.max(0, Math.min(total, ((Number) args[1]).longValue()));
                        }
                    }
                }
            }
            prune();
            if (items.isEmpty()) finish();
        }

        @Override public void onBecameForeground() {
            if (service == null && !starting) refresh();
        }

        @Override public void onBecameBackground() {
            if (service == null && !starting) refresh();
        }

        void refresh() {
            AndroidUtilities.cancelRunOnUIThread(refresh);
            if (session != this) return;
            prune();
            if (items.isEmpty() || !LiveUpdates.enabled()) {
                finish();
            } else if (service == null) {
                if (starting) return;
                starting = true;
                try {
                    Context context = ApplicationLoader.applicationContext;
                    if (context.startService(new Intent(context, LiveTransferService.class)) != null) {
                        return;
                    }
                } catch (RuntimeException e) {
                    FileLog.e(e); // system can disallow starting a service from the background
                }
                starting = false;
                finish(); // never restart or interrupt the actual transfer
            } else {
                try {
                    service.publish(this);
                    AndroidUtilities.runOnUIThread(refresh, 1000);
                } catch (RuntimeException e) {
                    FileLog.e(e);
                    finish();
                }
            }
        }

        void finish() {
            if (session != this) return;
            session = null;
            AndroidUtilities.cancelRunOnUIThread(refresh);
            ForegroundDetector.getInstance().removeListener(this);
            for (int account = 0; account < observing.length; account++) {
                if (observing[account]) {
                    for (int event : events) NotificationCenter.getInstance(account).removeObserver(this, event);
                }
            }
            items.clear();
            if (service != null) {
                service.foreground = false;
                service.stopForeground(STOP_FOREGROUND_REMOVE);
                service.stopSelf();
                service = null;
            }
        }
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Session state = session;
        if (state == null || !LiveUpdates.enabled()) {
            if (state != null) state.finish();
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        state.service = this;
        state.starting = false;
        state.prune();
        String action = intent == null ? null : intent.getAction();
        if (("pause".equals(action) || "cancel".equals(action)) &&
                intent.getLongExtra("revision", -1) == state.revision && state.items.size() == 1 &&
                TextUtils.isEmpty(SharedConfig.passcodeHash)) {
            Transfer item = state.items.get(0);
            if (item.active()) {
                if (item.upload && "cancel".equals(action)) {
                    SendMessagesHelper.getInstance(item.account).cancelSendingMessage(item.message);
                } else if (!item.upload) {
                    FileLoader.getInstance(item.account).cancelLoadFile(item.document);
                    if ("cancel".equals(action)) {
                        item.message.putInDownloadsStore = false;
                        DownloadController.getInstance(item.account).onDownloadFail(item.message, 1);
                    }
                }
                state.finish();
                return START_NOT_STICKY;
            }
        }
        state.refresh();
        return START_NOT_STICKY;
    }

    private Notification.Action action(Session state, String name, int label) {
        // Unique identity per revision. Reusing an old pending intent must not cancel a later file.
        Intent intent = new Intent(this, LiveTransferService.class).setAction(name)
                .setData(android.net.Uri.parse("materialless-transfer:" + state.revision + "/" + name))
                .putExtra("revision", state.revision);
        PendingIntent pending = PendingIntent.getService(this, ID, intent, FLAGS);
        return new Notification.Action.Builder(null, LocaleController.getString(label), pending)
                .setAuthenticationRequired(true).build();
    }

    private void publish(Session state) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        if (channel == null) {
            channel = new NotificationChannel(CHANNEL, LocaleController.getString(R.string.LiveTransferChannel), NotificationManager.IMPORTANCE_DEFAULT);
            channel.setSound(null, null);
            channel.enableVibration(false);
            channel.enableLights(false);
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
        } else if (channel.getImportance() == NotificationManager.IMPORTANCE_NONE) {
            state.finish();
            return;
        }
        long bytes = 0, size = 0;
        int uploads = 0;
        for (Transfer item : state.items) {
            bytes += Math.min(item.bytes, item.size);
            size += item.size;
            if (item.upload) uploads++;
        }
        long now = SystemClock.elapsedRealtime();
        long elapsed = state.lastTime != 0 ? now - state.lastTime : 0;
        long delta = bytes - state.lastBytes;
        long speed = elapsed > 0 && delta > 0 ? (long) (delta * 1000.0 / elapsed) : 0;
        state.lastTime = now;
        state.lastBytes = bytes;
        int count = state.items.size();
        int progress = (int) Math.max(0, Math.min(100, size > 0 ? 100.0 * bytes / size : 0));
        String title = LocaleController.getString(uploads == 0 ? R.string.Downloading : uploads == count ? R.string.LiveTransferUpload : R.string.LiveTransferActive);
        String text = LocaleController.formatString(R.string.OfS, AndroidUtilities.formatFileSize(bytes), AndroidUtilities.formatFileSize(size));
        if (speed > 0) {
            text += " · " + LocaleController.formatString(R.string.LiveTransferSpeed, AndroidUtilities.formatFileSize(speed));
            long eta = (size - bytes) / speed;
            if (eta > 0 && eta <= 86400 * 7) text += " · " + AndroidUtilities.formatShortDuration((int) eta);
        }
        // A generic launch does not expose a chat, filename, account, or secret in a lock-screen notification.
        Intent open = new Intent(this, LaunchActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(uploads == count ? android.R.drawable.stat_sys_upload : android.R.drawable.stat_sys_download)
                .setContentTitle(title).setContentText(text)
                .setContentIntent(PendingIntent.getActivity(this, ID, open, FLAGS))
                .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setProgress(100, progress, false)
                .setShortCriticalText(progress + "%").setRequestPromotedOngoing(true);
        if (count == 1 && TextUtils.isEmpty(SharedConfig.passcodeHash)) {
            if (!state.items.get(0).upload) builder.addAction(action(state, "pause", R.string.AccActionPause));
            builder.addAction(action(state, "cancel", R.string.Cancel));
        }
        if (!foreground) {
            startForeground(ID, builder.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            foreground = true;
        } else {
            manager.notify(ID, builder.build());
        }
    }

    @Override public void onTimeout(int startId, int fgsType) {
        if (session != null && session.service == this) session.finish();
        else stopSelf(startId);
    }

    @Override public void onDestroy() {
        if (session != null && session.service == this) session.finish();
        super.onDestroy();
    }
}
