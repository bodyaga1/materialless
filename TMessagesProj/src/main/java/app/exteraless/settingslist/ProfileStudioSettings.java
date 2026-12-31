package app.exteraless.settingslist;

import android.content.SharedPreferences;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;

import app.exteraless.features.AvatarShapeIds;
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.premium.ProfileDesignSync;

/** Account + signed peer scoped, independent of global avatar preferences. */
public final class ProfileStudioSettings {
    private ProfileStudioSettings() {}

    public static int read(int account, long peer) {
        long owner = UserConfig.getInstance(account).getClientUserId();
        if (owner <= 0 || peer == 0) return ProfileStudioStyle.DEFAULT;
        if (owner == peer) {
            PublicProfileDesign own = ProfileDesignSync.ownSnapshot(owner);
            if (own != null) return own.style();
        }
        try {
            int local = MessagesController.getMainSettings(account).getInt(
                    ProfileStudioStyle.preferenceKey(owner, peer), ProfileStudioDraft.INHERIT);
            if (ProfileStudioStyle.valid(local)) return local;
        } catch (ClassCastException ignored) {}
        PublicProfileDesign remote = owner == peer ? null : ProfileDesignSync.remote(peer);
        return remote == null ? ProfileStudioStyle.DEFAULT : remote.style();
    }

    public static int readShape(int account, long peer) {
        int value = readOverride(account, peer, "_shape");
        if (AvatarShapeIds.available(value)) return value;
        PublicProfileDesign remote = foreignDesign(account, peer);
        return remote == null ? ProfileStudioDraft.INHERIT : remote.shape();
    }

    public static int readFrame(int account, long peer) {
        int value = readOverride(account, peer, "_frame");
        if (AvatarFrameValues.validPreference(value)) return value;
        PublicProfileDesign remote = foreignDesign(account, peer);
        return remote == null ? ProfileStudioDraft.INHERIT : remote.frame();
    }

    public static PublicProfileDesign foreignDesign(int account, long peer) {
        long owner = UserConfig.getInstance(account).getClientUserId();
        return owner > 0 && peer > 0 && peer != owner ? ProfileDesignSync.remote(peer) : null;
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
        PublicProfileDesign own = self && peer == UserConfig.getInstance(account).getClientUserId()
                ? ProfileDesignSync.ownSnapshot(peer) : null;
        if (own != null) return new ProfileStudioDraft(own.style(), own.shape(), own.frame(), AvatarPhotoCropValues.decode(own.crop()), own.palette());
        int shape = readOverride(account, peer, "_shape"), frame = readOverride(account, peer, "_frame");
        return new ProfileStudioDraft(read(account, peer),
                self ? AvatarShapeIds.resolve(inheritedShape) : AvatarShapeIds.available(shape) ? shape : ProfileStudioDraft.INHERIT,
                self ? AvatarFrameValues.resolve(inheritedFrame) : AvatarFrameValues.validPreference(frame) ? frame : ProfileStudioDraft.INHERIT,
                self && ownCrop != null ? ownCrop : AvatarPhotoCropValues.DEFAULT,
                self && BuiltInFeatures.profileAvatarPalette());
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
