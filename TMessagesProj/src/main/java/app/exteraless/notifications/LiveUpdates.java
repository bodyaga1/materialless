package app.exteraless.notifications;

import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.voip.VoIPService;

import app.exteraless.features.BuiltInFeatures;

/** Optional Android 16+ ongoing notifications. Ordinary Telegram notifications are independent. */
public final class LiveUpdates {
    public static final String PREF_KEY = "live_updates";

    private LiveUpdates() {}

    public static boolean enabled() {
        final Context context = ApplicationLoader.applicationContext;
        if (Build.VERSION.SDK_INT < 36 || context == null) return false;
        try {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            return BuiltInFeatures.bool(PREF_KEY, false) && manager != null && manager.areNotificationsEnabled();
        } catch (ClassCastException | SecurityException ignored) {
            return false;
        }
    }

    public static void onPreferenceChanged() {
        if (Build.VERSION.SDK_INT < 36) return;
        AndroidUtilities.runOnUIThread(() -> {
            LiveTransferService.onPreferenceChanged();
            VoIPService service = VoIPService.getSharedInstance();
            if (service != null) {
                service.refreshLiveUpdateNotification();
            }
        });
    }
}
