package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

/** Shared tonal surfaces for the release notes and the profile. */
public final class ExpressiveStyle {
    public final int canvas, surface, hero, primary, text, secondary, outline;
    public final boolean dark;
    private final float[] seed = new float[3];

    public ExpressiveStyle(Theme.ResourcesProvider provider) {
        this(Theme.getColor(Theme.key_windowBackgroundGray, provider), Theme.getColor(Theme.key_featuredStickers_addButton, provider));
    }

    /** Dialogs can have a local dark surface; use the actual app theme's accent, not media's fixed blue. */
    public static ExpressiveStyle dialog(Theme.ResourcesProvider provider) {
        return new ExpressiveStyle(Theme.getColor(Theme.key_dialogBackground, provider), Theme.getColor(Theme.key_featuredStickers_addButton));
    }

    /** Dark media controls keep captions and icons readable over light and dark photos. */
    public static ExpressiveStyle media(Theme.ResourcesProvider provider) {
        return new ExpressiveStyle(0xff141418, Theme.getColor(Theme.key_featuredStickers_addButton, provider));
    }

    ExpressiveStyle(int background, int accent) {
        background |= 0xff000000;
        accent |= 0xff000000;
        dark = ColorUtils.calculateLuminance(background) < .35;
        ColorUtils.colorToHSL(accent, seed);
        if (seed[1] < .06f) seed[0] = 25;
        seed[1] = Math.max(.34f, Math.min(.69f, seed[1]));
        canvas = mix(background, tone(0, dark ? .063f : .972f, .34f), .78f);
        surface = tone(0, dark ? .112f : .923f, .38f);
        hero = tone(0, dark ? .195f : .855f, .94f);
        primary = tone(0, dark ? .754f : .367f, 1f);
        text = tone(0, dark ? .931f : .117f, .46f);
        secondary = mix(text, surface, dark ? .27f : .24f);
        outline = mix(canvas, text, .19f);
    }

    private int tone(float shift, float lightness, float saturation) {
        return ColorUtils.HSLToColor(new float[]{(seed[0] + shift + 360) % 360, seed[1] * saturation, lightness});
    }

    public int pastel(float shift) { return tone(shift, dark ? .76f : .825f, 1f); }
    public int accent(float shift) { return tone(shift, dark ? .765f : .315f, 1f); }
    public static int mix(int from, int to, float t) { return ColorUtils.blendARGB(from, to, t); }

    /** A tonal action that keeps the theme's text and icons legible together. */
    public static int actionSurface(int background, int accent, int foreground) {
        int base = background | 0xff000000;
        int ink = foreground | 0xff000000;
        if (ColorUtils.calculateContrast(ink, base) < 4.5) {
            base = ColorUtils.calculateLuminance(ink) > .18 ? Color.BLACK : Color.WHITE;
        }
        for (int i = 10; i > 0; i--) {
            // Float interpolation can round two opaque alphas down to 254.
            int surface = mix(base, accent, i * .045f) | 0xff000000;
            if (ColorUtils.calculateContrast(ink, surface) >= 4.5) return surface;
        }
        return base;
    }

    public static int ink(int bg) {
        bg |= 0xff000000;
        if (ColorUtils.calculateContrast(0xff211812, bg) >= 4.5) return 0xff211812;
        return ColorUtils.calculateContrast(Color.WHITE, bg) >= 4.5 ? Color.WHITE : Color.BLACK;
    }

    public static GradientDrawable shape(int color, int top, int bottom) {
        GradientDrawable d = new GradientDrawable();
        float a = dp(top), b = dp(bottom);
        d.setCornerRadii(new float[]{a,a,a,a,b,b,b,b});
        d.setColor(color);
        return d;
    }

    public static Drawable button(int color, int radius, int stroke) {
        GradientDrawable body = shape(color, radius, radius);
        if (stroke != 0) body.setStroke(dp(1), stroke);
        return ripple(body, ink(color));
    }

    public static Drawable ripple(GradientDrawable body, int foreground) {
        return new RippleDrawable(ColorStateList.valueOf((foreground & 0xffffff) | 0x23000000), body, null);
    }

    public static TextView label(Context context, CharSequence value, float size, int color, boolean bold) {
        TextView v = new TextView(context);
        v.setText(value);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        v.setTypeface(bold ? AndroidUtilities.bold() : AndroidUtilities.regular());
        v.setTextColor(color);
        v.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        v.setIncludeFontPadding(false);
        return v;
    }

    public static LinearLayout.LayoutParams row(int w, int h, float weight, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight);
        p.topMargin = dp(top);
        return p;
    }

    private static final int[] SETTINGS_HUES = {0, 27, -34, 57, 91, 126, 158, 187, 217, 240, 273, 310};

    public int settingsAccent(int seed) {
        return pastel(SETTINGS_HUES[Math.floorMod(seed ^ (seed >>> 11), SETTINGS_HUES.length)]);
    }

    public static Drawable settingsBadge(int seed, int color) {
        int outline = Math.floorMod(seed ^ (seed >>> 17), ExpressiveSettings.SECTION_ICON_SHAPE_COUNT);
        ExpressiveSettings.SectionShapeDrawable shape = new ExpressiveSettings.SectionShapeDrawable(outline);
        shape.setColor(color);
        return shape;
    }

    public static Drawable settingsPress(int top, int bottom, boolean dark) {
        return new RippleDrawable(ColorStateList.valueOf(dark ? 0x59000000 : 0x26000000),
                null, shape(Color.WHITE, top, bottom));
    }

    public static ImageView badge(Context context, int icon, int color, int lobes, int inset) {
        ImageView view = new ImageView(context) {
            private final Path path = new Path();
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
                super.onSizeChanged(w, h, oldW, oldH);
                ExpressiveSettings.cookie(path, w / 2f, h / 2f, Math.min(w, h) / 2f, lobes, .091f);
                paint.setColor(color);
            }

            @Override protected void onDraw(Canvas canvas) {
                canvas.drawPath(path, paint);
                super.onDraw(canvas);
            }
        };
        view.setImageResource(icon);
        view.setColorFilter(ink(color));
        view.setPadding(dp(inset), dp(inset), dp(inset), dp(inset));
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }
}
