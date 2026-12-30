package app.exteraless.chats;

import android.content.SharedPreferences;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;

/** Local-only storage; both the owner and signed dialog identity are required. No Telegram RPC. */
public final class LocalChatAppearanceStore {
    private LocalChatAppearanceStore() {}

    public static LocalChatAppearance read(int account, long dialog) {
        long owner = UserConfig.getInstance(account).getClientUserId();
        if (owner <= 0 || dialog == 0) return LocalChatAppearance.DEFAULT;
        try {
            int value = MessagesController.getMainSettings(account).getInt(LocalChatAppearance.key(owner, dialog), 0);
            return LocalChatAppearance.decode(value);
        } catch (ClassCastException ignored) {
            return LocalChatAppearance.DEFAULT;
        }
    }

    public static boolean write(int account, long owner, long dialog, LocalChatAppearance style) {
        if (owner <= 0 || dialog == 0 || style == null || !style.valid()
                || UserConfig.getInstance(account).getClientUserId() != owner) return false;
        SharedPreferences.Editor editor = MessagesController.getMainSettings(account).edit();
        String key = LocalChatAppearance.key(owner, dialog);
        if (style.equals(LocalChatAppearance.DEFAULT)) editor.remove(key);
        else editor.putInt(key, style.encode());
        editor.apply();
        return true;
    }
}
