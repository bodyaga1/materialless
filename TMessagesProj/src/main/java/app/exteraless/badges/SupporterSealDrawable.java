package app.exteraless.badges;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;

import java.lang.ref.WeakReference;

import app.exteraless.appearance.MaterialMotion;
import org.telegram.messenger.LiteMode;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Stars.StarsReactionsSheet;

import org.telegram.messenger.R;
import org.telegram.ui.Components.AnimatedEmojiDrawable;

/** The native artwork is intentionally not recolored by emoji-status tinting. */
public final class SupporterSealDrawable extends Drawable {
    private static Bitmap artwork, backside;
    private final WeakReference<View> parent;
    private StarsReactionsSheet.Particles particles;
    private final Rect particleBounds = new Rect();
    private long lastParticleDraw;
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

    static synchronized Bitmap backside(Context context) {
        if (backside == null) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inScaled = false;
            backside = BitmapFactory.decodeResource(context.getResources(), R.drawable.materialless_supporter_seal_back, options);
        }
        return backside;
    }

    private SupporterSealDrawable(View parent) {
        this.parent = new WeakReference<>(parent);
        bitmap = artwork(parent.getContext());
    }

    public static void set(View parent, AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable slot, long id, boolean animated) {
        if (id == SupporterBadge.DISPLAY_ID) {
            if (!(slot.getDrawable() instanceof SupporterSealDrawable)) {
                slot.set(new SupporterSealDrawable(parent), animated);
            }
        } else {
            slot.set(id, animated);
        }
    }

    @Override public void draw(Canvas canvas) {
        // Same native radial star effect as exteraGram's name badges. Drive it
        // only from visible draws (no permanent callback on recycled rows).
        View host = parent.get();
        Rect bounds = getBounds();
        if (host != null && host.isAttachedToWindow() && host.isShown()
                && host.getWindowVisibility() == View.VISIBLE && !bounds.isEmpty() && paint.getAlpha() > 0
                && MaterialMotion.enabled() && LiteMode.isEnabled(LiteMode.FLAG_PARTICLES)) {
            long now = android.os.SystemClock.elapsedRealtime();
            boolean fresh = particles == null;
            if (fresh) particles = new StarsReactionsSheet.Particles(StarsReactionsSheet.Particles.TYPE_RADIAL, 5);
            if (fresh || !particleBounds.equals(bounds)) {
                if (!fresh) {
                    int dx = bounds.left - particleBounds.left, dy = bounds.top - particleBounds.top;
                    for (StarsReactionsSheet.Particles.Particle star : particles.particles) {
                        star.x += dx;
                        star.y += dy;
                    }
                }
                particleBounds.set(bounds);
                // The cookie fills more of its square than exteraGram's arrow;
                // allow the radial stars to emerge a little beyond its outline.
                int padding = Math.max(1, bounds.width() / 6);
                particles.setBounds(bounds.left - padding, bounds.top - padding,
                        bounds.right + padding, bounds.bottom + padding);
            }
            particles.process();
            if (fresh || now - lastParticleDraw > 350) {
                // Prime the native renderer's clock after an off-screen gap.
                for (StarsReactionsSheet.Particles.Particle star : particles.particles) {
                    particles.gen(star, System.currentTimeMillis(), true);
                }
                particles.process();
            }
            lastParticleDraw = now;
            // The seal retains its own caramel palette; the stars follow the
            // surrounding theme in the same way as other status particles.
            particles.draw(canvas, Theme.getColor(Theme.key_profile_verifiedBackground), paint.getAlpha() / 255f);
            host.postInvalidateDelayed(66);
        } else {
            particles = null;
        }
        if (bitmap != null) canvas.drawBitmap(bitmap, null, bounds, paint);
    }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { /* preserve branded colors */ }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
