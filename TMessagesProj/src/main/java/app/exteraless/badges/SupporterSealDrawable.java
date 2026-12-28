package app.exteraless.badges;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import org.telegram.messenger.R;
import org.telegram.ui.Components.AnimatedEmojiDrawable;

/** The native artwork is intentionally not recolored by emoji-status tinting. */
public final class SupporterSealDrawable extends Drawable {
    private static Bitmap artwork;
    private final Bitmap bitmap;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    static synchronized Bitmap artwork(Context context) {
        if (artwork == null) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inScaled = false;
            artwork = BitmapFactory.decodeResource(context.getResources(), R.drawable.materialless_supporter_seal, options);
        }
        return artwork;
    }

    private SupporterSealDrawable(Context context) {
        bitmap = artwork(context);
    }

    public static void set(Context context, AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable slot, long id, boolean animated) {
        if (id == SupporterBadge.DISPLAY_ID) {
            if (!(slot.getDrawable() instanceof SupporterSealDrawable)) {
                slot.set(new SupporterSealDrawable(context), animated);
            }
        } else {
            slot.set(id, animated);
        }
    }

    @Override public void draw(Canvas canvas) {
        if (bitmap != null) canvas.drawBitmap(bitmap, null, getBounds(), paint);
    }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { /* preserve branded colors */ }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
