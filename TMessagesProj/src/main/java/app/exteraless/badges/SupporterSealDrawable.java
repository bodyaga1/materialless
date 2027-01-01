package app.exteraless.badges;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import java.lang.ref.WeakReference;

import app.exteraless.appearance.MaterialMotion;
import org.telegram.messenger.LiteMode;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Stars.StarsReactionsSheet;

import org.telegram.messenger.R;
import org.telegram.ui.Components.AnimatedEmojiDrawable;

/** The native artwork is intentionally not recolored by emoji-status tinting. */
public final class SupporterSealDrawable extends Drawable {
    private static final Bitmap[] ARTWORK = new Bitmap[SupporterBadge.Kind.values().length];
    private static final Bitmap[] BACKSIDE = new Bitmap[ARTWORK.length];
    private static final Bitmap[] THUMBNAILS = new Bitmap[ARTWORK.length];
    private final WeakReference<View> parent;
    private StarsReactionsSheet.Particles particles;
    private final Rect particleBounds = new Rect();
    private long lastParticleDraw;
    private final Bitmap bitmap;
    private final SupporterBadge.Kind kind;
    private final RectF orbitBounds = new RectF();
    private final Paint orbitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    static synchronized Bitmap artwork(Context context, SupporterBadge.Kind kind) {
        return texture(context, kind, false);
    }

    static synchronized Bitmap backside(Context context, SupporterBadge.Kind kind) {
        return texture(context, kind, true);
    }

    private static Bitmap texture(Context context, SupporterBadge.Kind kind, boolean back) {
        Bitmap[] cache = back ? BACKSIDE : ARTWORK;
        int index = kind.ordinal();
        if (cache[index] == null) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inScaled = false;
            cache[index] = BitmapFactory.decodeResource(context.getResources(), resource(kind, back), options);
        }
        return cache[index];
    }

    /** Small static front artwork: no animation, serial or full-size texture allocation. */
    static synchronized Bitmap thumbnail(Context context, SupporterBadge.Kind kind) {
        int index = kind.ordinal();
        if (THUMBNAILS[index] == null) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inScaled = false;
            options.inSampleSize = 4;
            THUMBNAILS[index] = BitmapFactory.decodeResource(context.getResources(), resource(kind, false), options);
        }
        return THUMBNAILS[index];
    }

    private static int resource(SupporterBadge.Kind kind, boolean back) {
        return switch (kind) {
            case TREE -> back ? R.drawable.materialless_badge_tree_back : R.drawable.materialless_badge_tree;
            case ORBIT -> back ? R.drawable.materialless_badge_orbit_back : R.drawable.materialless_badge_orbit;
            case GUITAR_YUI -> back ? R.drawable.materialless_badge_guitar_yui_back : R.drawable.materialless_badge_guitar_yui;
            case GUITAR_MIO -> back ? R.drawable.materialless_badge_guitar_mio_back : R.drawable.materialless_badge_guitar_mio;
            case GUITAR_AZUSA -> back ? R.drawable.materialless_badge_guitar_azusa_back : R.drawable.materialless_badge_guitar_azusa;
            case PIONEER -> back ? R.drawable.materialless_badge_pioneer_back : R.drawable.materialless_badge_pioneer;
            case END_CRYSTAL -> back ? R.drawable.materialless_badge_end_crystal_back : R.drawable.materialless_badge_end_crystal;
            case TOTEM -> back ? R.drawable.materialless_badge_totem_back : R.drawable.materialless_badge_totem;
            case SKIPPY -> back ? R.drawable.materialless_badge_skippy_back : R.drawable.materialless_badge_skippy;
            case GOLDEN_APPLE -> back ? R.drawable.materialless_badge_golden_apple_back : R.drawable.materialless_badge_golden_apple;
            case CLAUDE_ORANGE -> back ? R.drawable.materialless_badge_claude_orange_back : R.drawable.materialless_badge_claude_orange;
            case SUPPORTER_SILVER -> back ? R.drawable.materialless_badge_supporter_silver_back : R.drawable.materialless_badge_supporter_silver;
            case SUPPORTER_GOLD -> back ? R.drawable.materialless_badge_supporter_gold_back : R.drawable.materialless_badge_supporter_gold;
            case SUPPORTER_DIAMOND -> back ? R.drawable.materialless_badge_supporter_diamond_back : R.drawable.materialless_badge_supporter_diamond;
            case SUPPORTER -> back ? R.drawable.materialless_supporter_seal_back : R.drawable.materialless_supporter_seal;
        };
    }

    private SupporterSealDrawable(View parent, SupporterBadge.Kind kind) {
        this.parent = new WeakReference<>(parent);
        this.kind = kind;
        bitmap = artwork(parent.getContext(), kind);
    }

    public static void set(View parent, AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable slot, long id, boolean animated) {
        SupporterBadge.Kind kind = SupporterBadge.Kind.fromDisplayId(id);
        if (kind != null && !kind.isAvailable()) {
            slot.set((Drawable) null, animated);
        } else if (kind != null) {
            if (!(slot.getDrawable() instanceof SupporterSealDrawable seal) || seal.kind != kind) {
                slot.set(new SupporterSealDrawable(parent, kind), animated);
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
            int particleColor = switch (kind) {
                case TREE -> 0xffd9ecff;
                case ORBIT -> 0xffc7b9ff;
                case GUITAR_YUI -> 0xffffcf86;
                case GUITAR_MIO -> 0xffc0d8f6;
                case GUITAR_AZUSA -> 0xffffa7ba;
                case PIONEER -> 0xffffd78d;
                case CLAUDE_ORANGE -> 0xffffb16d;
                case END_CRYSTAL -> 0xffda9dff;
                case TOTEM -> 0xfff7d66b;
                case SKIPPY -> 0xffffd968;
                case GOLDEN_APPLE -> 0xffffc848;

                case SUPPORTER_SILVER -> 0xffc7ccd5;
                case SUPPORTER_GOLD -> 0xffffd678;
                case SUPPORTER_DIAMOND -> 0xffb7eaff;
                default -> Theme.getColor(Theme.key_profile_verifiedBackground);
            };
            float particleAlpha = paint.getAlpha() / 255f;
            // Keep the five native sparks at chat size; only their material
            // highlight pulses. They are drawn behind the emblem, never over it.
            if (kind == SupporterBadge.Kind.SUPPORTER_SILVER
                    || kind == SupporterBadge.Kind.SUPPORTER_GOLD || kind == SupporterBadge.Kind.SUPPORTER_DIAMOND) {
                final float glint = .24f + .46f * (.5f + .5f * (float) Math.sin((now % 2400L) * Math.PI / 1200f));
                final int highlight = kind == SupporterBadge.Kind.SUPPORTER_GOLD ? 0xfffff1ae
                        : kind == SupporterBadge.Kind.SUPPORTER_DIAMOND ? 0xffe6faff : 0xfff6f7fa;
                particleColor = ColorUtils.blendARGB(particleColor, highlight, glint);
                particleAlpha *= .76f;
            }
            particles.draw(canvas, particleColor, particleAlpha);
            host.postInvalidateDelayed(66);
        } else {
            particles = null;
        }
        if (kind == SupporterBadge.Kind.ORBIT) drawOrbitArc(canvas, bounds, false);
        if (bitmap != null) canvas.drawBitmap(bitmap, null, bounds, paint);
        if (kind == SupporterBadge.Kind.ORBIT) drawOrbitArc(canvas, bounds, true);
    }
    private void drawOrbitArc(Canvas canvas, Rect bounds, boolean front) {
        float cx = bounds.exactCenterX(), cy = bounds.exactCenterY(), radius = bounds.width() * .52f;
        orbitBounds.set(cx - radius, cy - radius * .36f, cx + radius, cy + radius * .36f);
        canvas.save();
        canvas.rotate(-27f, cx, cy);
        orbitPaint.setStyle(Paint.Style.STROKE);
        orbitPaint.setStrokeWidth(Math.max(1f, bounds.width() * .048f));
        orbitPaint.setStrokeCap(Paint.Cap.ROUND);
        orbitPaint.setColor(front ? 0xffe6e2fc : 0xff8e82b0);
        orbitPaint.setAlpha(paint.getAlpha());
        canvas.drawArc(orbitBounds, front ? 0 : 180, 180f, false, orbitPaint);
        canvas.restore();
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { /* preserve branded colors */ }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
