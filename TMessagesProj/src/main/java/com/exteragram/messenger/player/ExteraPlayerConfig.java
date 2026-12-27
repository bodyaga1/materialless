package com.exteragram.messenger.player;

import android.content.SharedPreferences;
import org.telegram.messenger.MessagesController;

/** Materialless adaptation: exteraGram's local presentation preferences. */
public final class ExteraPlayerConfig {
    private static SharedPreferences prefs() { return MessagesController.getGlobalMainSettings(); }
    static boolean getPlayerCoverColors() { return prefs().getBoolean("exteraMusicCoverColors", false); }
    static void setPlayerCoverColors(boolean value) { prefs().edit().putBoolean("exteraMusicCoverColors", value).apply(); }
    static boolean getLyricsOnline() { return prefs().getBoolean("exteraMusicLyricsOnline", false); }
    static void setLyricsOnline(boolean value) { prefs().edit().putBoolean("exteraMusicLyricsOnline", value).apply(); }
    static int getPlayerMode() { return Math.max(0, Math.min(2, prefs().getInt("exteraMusicMode", 0))); }
    static void setPlayerMode(int value) { prefs().edit().putInt("exteraMusicMode", value).apply(); }
    static boolean getPlayerSpeedPitch() { return prefs().getBoolean("exteraMusicPitch", false); }
    static void setPlayerSpeedPitch(boolean value) { prefs().edit().putBoolean("exteraMusicPitch", value).apply(); }
    static boolean getPlayerRhythmBackground() { return prefs().getBoolean("exteraMusicRhythm", true); }
    static void setPlayerRhythmBackground(boolean enabled) { prefs().edit().putBoolean("exteraMusicRhythm", enabled).apply(); }
    public static boolean styleSelected() {
        return app.exteraless.appearance.AppearanceConfig.md3Player()
            && app.exteraless.appearance.AppearanceConfig.useExteraMusicPlayer();
    }
    public static boolean pitchForCurrentStyle() {
        return styleSelected() && getPlayerSpeedPitch();
    }
    static int getLyricsProgress() { return 1; }
    static int getLyricsSubtitle() { return 1; }
}
