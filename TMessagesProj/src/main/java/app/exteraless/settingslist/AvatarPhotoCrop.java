package app.exteraless.settingslist;

import android.graphics.Canvas;
import android.graphics.drawable.Drawable;

import org.telegram.messenger.ImageReceiver;
import org.telegram.ui.Components.AvatarDrawable;

import app.exteraless.features.BuiltInFeatures;

/** Draw-time framing only; does not modify or export the avatar image. */
public final class AvatarPhotoCrop {
    private AvatarPhotoCrop() {}

    public static AvatarPhotoCropValues read() {
        try {
            return AvatarPhotoCropValues.decode(BuiltInFeatures.integer(
                    AvatarPhotoCropValues.KEY, AvatarPhotoCropValues.DEFAULT_PREFERENCE));
        } catch (ClassCastException ignored) {
            return AvatarPhotoCropValues.DEFAULT;
        }
    }

    public static void save(AvatarPhotoCropValues value) {
        BuiltInFeatures.setInt(AvatarPhotoCropValues.KEY, value.encode());
    }

    public static boolean canCrop(ImageReceiver receiver) {
        if (receiver == null) return false;
        Drawable drawable = receiver.getDrawable();
        return drawable != null && !(drawable instanceof AvatarDrawable);
    }

    /** Call within the untransformed avatar mask; restore the returned save count before decorations. */
    public static int apply(Canvas canvas, AvatarPhotoCropValues value, float left, float top,
                            float width, float height, float strength) {
        if (value == null || width <= 0f || height <= 0f) return 0;
        float zoom = value.scale(strength);
        if (zoom <= 1f) return 0;
        int save = canvas.save();
        canvas.translate(value.shiftX(width, strength), value.shiftY(height, strength));
        canvas.scale(zoom, zoom, left + width * .5f, top + height * .5f);
        return save;
    }

    /** Draw a receiver whose image coordinates have already been assigned. */
    public static void drawImage(Canvas canvas, ImageReceiver receiver, AvatarPhotoCropValues value, float strength) {
        if (receiver == null) return;
        int save = canCrop(receiver) ? apply(canvas, value, receiver.getImageX(), receiver.getImageY(),
                receiver.getImageWidth(), receiver.getImageHeight(), strength) : 0;
        try {
            receiver.draw(canvas);
        } finally {
            if (save != 0) canvas.restoreToCount(save);
        }
    }
}
