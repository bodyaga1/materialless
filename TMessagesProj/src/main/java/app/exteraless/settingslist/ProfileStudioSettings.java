package app.exteraless.settingslist;

import android.content.SharedPreferences;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;

import app.exteraless.features.AvatarShapeIds;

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

    public static int readShape(int account, long peer) {
        int value = readOverride(account, peer, "_shape");
        return AvatarShapeIds.available(value) ? value : ProfileStudioDraft.INHERIT;
    }

    public static int readFrame(int account, long peer) {
        int value = readOverride(account, peer, "_frame");
        return AvatarFrameValues.validPreference(value) ? value : ProfileStudioDraft.INHERIT;
    }

    private static int readOverride(int account, long peer, String suffix) {
        long owner = UserConfig.getInstance(account).getClientUserId();
        if (owner <= 0 || peer == 0) return ProfileStudioDraft.INHERIT;
        try {
            return MessagesController.getMainSettings(account).getInt(
                    ProfileStudioStyle.preferenceKey(owner, peer) + suffix, ProfileStudioDraft.INHERIT);
        } catch (ClassCastException ignored) {
            return ProfileStudioDraft.INHERIT;
        }
    }

    public static ProfileStudioDraft readDraft(int account, long peer, boolean self,
                                               int inheritedShape, int inheritedFrame, AvatarPhotoCropValues ownCrop) {
        return new ProfileStudioDraft(read(account, peer),
                self ? AvatarShapeIds.resolve(inheritedShape) : readShape(account, peer),
                self ? AvatarFrameValues.resolve(inheritedFrame) : readFrame(account, peer),
                self && ownCrop != null ? ownCrop : AvatarPhotoCropValues.DEFAULT);
    }

    /** Persist the local peer overrides together with its original style key. */
    public static boolean writeDraft(int account, long owner, long peer, boolean self, ProfileStudioDraft draft) {
        if (owner <= 0 || peer == 0 || UserConfig.getInstance(account).getClientUserId() != owner
                || self != (peer == owner) || draft == null || !draft.valid(self)) return false;
        SharedPreferences.Editor editor = MessagesController.getMainSettings(account).edit();
        String key = ProfileStudioStyle.preferenceKey(owner, peer);
        setOrRemove(editor, key, self ? ProfileStudioStyle.withPosition(draft.style(), 0) : draft.style(), ProfileStudioStyle.DEFAULT);
        setOrRemove(editor, key + "_shape", self ? ProfileStudioDraft.INHERIT : draft.shape(), ProfileStudioDraft.INHERIT);
        setOrRemove(editor, key + "_frame", self ? ProfileStudioDraft.INHERIT : draft.frame(), ProfileStudioDraft.INHERIT);
        editor.apply();
        return true;
    }

    private static void setOrRemove(SharedPreferences.Editor editor, String key, int value, int inherited) {
        if (value == inherited) editor.remove(key);
        else editor.putInt(key, value);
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
