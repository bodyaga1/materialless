/*
 * Based on exteraGram for Android, Copyright @exteraGram, 2022-2026.
 * https://github.com/exteraSquad/exteraGram
 * GNU GPL v.3 or later, additional terms in ADDITIONAL_TERMS.exteragram.md.
 */
package app.exteraless.notifications;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.voip.VoIPActionsReceiver;
import org.telegram.messenger.voip.VoIPService;

@RequiresApi(36)
public final class LiveCallNotification {
    public static final String MICROPHONE = "app.exteraless.notifications.MICROPHONE";

    private LiveCallNotification() {}

    private static long callId(VoIPService service) {
        return service.getGroupCall() == null ? service.getCallID() : service.getGroupCallID();
    }

    private static boolean micAvailable(VoIPService service) {
        return callId(service) != 0 && !service.mutedByAdmin() && (service.getGroupCall() == null || !service.getGroupCall().rtmp_stream) &&
                service.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
                TextUtils.isEmpty(SharedConfig.passcodeHash);
    }

    public static void configure(VoIPService service, Notification.Builder builder, long duration, long session) {
        NotificationManager manager = service.getSystemService(NotificationManager.class);
        builder.setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
                .setColorized(manager == null || !manager.canPostPromotedNotifications()).setRequestPromotedOngoing(true);
        if (service.getGroupCall() != null || service.isConference()) {
            builder.setSmallIcon(service.isMicMute() ? R.drawable.voicechat_muted : R.drawable.voicechat_active);
        }
        if (duration < 0) return;
        builder.setShowWhen(true).setUsesChronometer(true).setWhen(System.currentTimeMillis() - duration);
        if (!micAvailable(service) || service.getAccount() < 0 || service.getAccount() >= UserConfig.MAX_ACCOUNT_COUNT) return;
        final long id = callId(service);
        final int account = service.getAccount();
        final long owner = UserConfig.getInstance(account).getClientUserId();
        if (owner == 0) return;
        final boolean muted = service.isMicMute();
        Intent intent = new Intent(service, VoIPActionsReceiver.class).setAction(MICROPHONE)
                .setData(Uri.parse("materialless-call:" + session + "/" + id + "/" + account + "/" + muted))
                .putExtra("call", id).putExtra("account", account).putExtra("owner", owner)
                .putExtra("session", session).putExtra("mute", !muted);
        PendingIntent action = PendingIntent.getBroadcast(service, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Icon icon = Icon.createWithResource(service, muted ? R.drawable.msg_voice_muted : R.drawable.msg_voice_unmuted);
        builder.addAction(new Notification.Action.Builder(icon, LocaleController.getString(muted ? R.string.VoipUnmute : R.string.VoipMute), action)
                .setAuthenticationRequired(true).build());
    }

    public static void handleMicrophone(VoIPService service, Intent intent, long session) {
        int account = service.getAccount();
        if (!LiveUpdates.enabled() || service != VoIPService.getSharedInstance() ||
                service.getCallState() != VoIPService.STATE_ESTABLISHED || !micAvailable(service) ||
                account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT ||
                intent.getLongExtra("session", -1) != session || intent.getLongExtra("call", 0) != callId(service) ||
                intent.getIntExtra("account", -1) != account ||
                intent.getLongExtra("owner", -1) != UserConfig.getInstance(account).getClientUserId() ||
                !intent.hasExtra("mute")) return;
        final boolean mute = intent.getBooleanExtra("mute", true);
        if (mute != service.isMicMute()) service.setMicMute(mute, false, true);
    }
}
