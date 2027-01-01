package app.exteraless.utils;

import android.os.Build;
import org.telegram.messenger.ApplicationLoader;
import tw.nekomimi.nekogram.NekoConfig;

/** Preserve the legacy toggle and provide the new interactive mode on Android 11+. */
public final class KeyboardDismissConfig {
    private KeyboardDismissConfig() {}

    public static int hideKeyboardOnScrollMode() {
        if (ApplicationLoader.applicationContext == null || !NekoConfig.hideKeyboardOnChatScroll.Bool()) return 0;
        return Build.VERSION.SDK_INT >= 30 && NekoConfig.hideKeyboardOnChatScrollMode.Int() == 2 ? 2 : 1;
    }

    public static void setHideKeyboardOnScrollMode(int mode) {
        if (mode < 0 || mode > 2) return;
        NekoConfig.hideKeyboardOnChatScrollMode.setConfigInt(mode == 2 && Build.VERSION.SDK_INT >= 30 ? 2 : 1);
        NekoConfig.hideKeyboardOnChatScroll.setConfigBool(mode != 0);
    }
}
