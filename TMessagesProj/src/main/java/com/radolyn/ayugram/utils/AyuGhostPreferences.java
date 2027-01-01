package com.radolyn.ayugram.utils;

import tw.nekomimi.nekogram.NekoConfig;

public class AyuGhostPreferences {
    public static final String ghostReadExclusionPrefix = "ghostModeReadExclusion_";
    public static final String ghostTypingExclusionPrefix = "ghostModeTypingExclusion_";
    private static String key(int account, String prefix, long dialogId) {
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        // Keep legacy untyped entries untouched; it would be unsafe to assign
        // read/typing exceptions to an unknown owner or dialog type.
        return owner == 0 ? null : "ayuScoped_" + prefix + owner + "_" + dialogId;
    }

    private static void set(int account, String prefix, long dialogId, boolean value) {
        String key = key(account, prefix, dialogId);
        if (key != null) NekoConfig.getPreferences().edit().putBoolean(key, value).apply();
    }

    private static boolean get(int account, String prefix, Long dialogId) {
        if (dialogId == null) return false;
        String key = key(account, prefix, dialogId);
        return key != null && NekoConfig.getPreferences().getBoolean(key, false);
    }

    public static void setGhostModeReadExclusion(int account, long chatId, boolean value) {
        set(account, ghostReadExclusionPrefix, chatId, value);
    }

    public static boolean getGhostModeReadExclusion(int account, Long chatId) {
        return get(account, ghostReadExclusionPrefix, chatId);
    }

    public static void setGhostModeTypingExclusion(int account, long chatId, boolean value) {
        set(account, ghostTypingExclusionPrefix, chatId, value);
    }

    public static boolean getGhostModeTypingExclusion(int account, Long chatId) {
        return get(account, ghostTypingExclusionPrefix, chatId);
    }
}
