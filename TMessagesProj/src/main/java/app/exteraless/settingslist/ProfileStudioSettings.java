package app.exteraless.settingslist;

import android.content.SharedPreferences;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;

/** Account + signed peer scoped, independent of global avatar preferences. */
public final class ProfileStudioSettings {
    private ProfileStudioSettings() {}

    public static int read(int account, long peer) {
        long owner = UserConfig.getInstance(account).getClientUserId();
        if (owner <= 0 || peer == 0) return ProfileStudioStyle.DEFAULT;
        try {
            return ProfileStudioStyle.resolve(MessagesController.getMainSettings(account).getInt(
                    ProfileStudioStyle.preferenceKey(owner, peer), ProfileStudioStyle.DEFAULT));
        } catch (ClassCastException ignored) {
            return ProfileStudioStyle.DEFAULT;
        }
    }

    /** Do not write to an account slot that has changed while its editor was open. */
    public static boolean write(int account, long owner, long peer, int value) {
        if (owner <= 0 || peer == 0 || UserConfig.getInstance(account).getClientUserId() != owner
                || !ProfileStudioStyle.valid(value)) return false;
        SharedPreferences.Editor editor = MessagesController.getMainSettings(account).edit();
        String key = ProfileStudioStyle.preferenceKey(owner, peer);
        if (value == ProfileStudioStyle.DEFAULT) editor.remove(key);
        else editor.putInt(key, value);
        editor.apply();
        return true;
    }
}
