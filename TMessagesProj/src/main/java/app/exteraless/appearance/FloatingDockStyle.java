package app.exteraless.appearance;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.drawable.shapes.PathShape;
import android.view.View;

import org.telegram.ui.ActionBar.Theme;

/** Цвета и drawable дока. Порт compute_colors / bar_background / search_* / touch_feedback. */
public final class FloatingDockStyle {

    private FloatingDockStyle() {
    }

    public static final class Colors {
        public int bar, barEnd, indicator, sel, unsel, border, badge, badgeText, searchAccent;

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Colors)) {
                return false;
            }
            Colors c = (Colors) o;
            return bar == c.bar && barEnd == c.barEnd && indicator == c.indicator && sel == c.sel && unsel == c.unsel
                    && border == c.border && badge == c.badge && badgeText == c.badgeText && searchAccent == c.searchAccent;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(bar, barEnd, indicator, sel, unsel, border, badge, badgeText, searchAccent);
        }
    }

    // ---------------------------------------------------------------- арифметика цвета
    private static int r(int c) {
        return (c >> 16) & 255;
    }

    private static int g(int c) {
        return (c >> 8) & 255;
    }

    private static int b(int c) {
        return c & 255;
    }

    public static int rgb(int r, int g, int b) {
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    public static int opaque(int c) {
        return c | 0xFF000000;
    }

    public static int mix(int a, int b, float t) {
        return rgb(Math.round(r(a) + (r(b) - r(a)) * t), Math.round(g(a) + (g(b) - g(a)) * t),
                Math.round(b(a) + (b(b) - b(a)) * t));
    }

    public static float lum(int c) {
        return 0.299f * r(c) + 0.587f * g(c) + 0.114f * b(c);
    }

    private static double luminance(int c) {
        return linear(r(c)) * .2126 + linear(g(c)) * .7152 + linear(b(c)) * .0722;
    }

    private static double linear(int value) {
        double channel = value / 255.0;
        return channel <= .04045 ? channel / 12.92 : Math.pow((channel + .055) / 1.055, 2.4);
    }

    public static double contrast(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        double lo = Math.min(la, lb), hi = Math.max(la, lb);
        return (hi + 0.05) / (lo + 0.05);
    }

    public static int readable(int fg, int bg) {
        return readable(fg, bg, bg);
    }

    static int readable(int fg, int start, int end) {
        if (minimumContrast(fg, start, end) >= 4.5) return fg;
        int black = rgb(0, 0, 0), white = rgb(255, 255, 255);
        int target = minimumContrast(black, start, end) >= minimumContrast(white, start, end) ? black : white;
        for (int step = 1; step <= 20; step++) {
            int color = mix(fg, target, step / 20f);
            if (minimumContrast(color, start, end) >= 4.5) return color;
        }
        return target;
    }

    private static double minimumContrast(int fg, int start, int end) {
        if (start == end) return contrast(fg, start);
        double result = Double.POSITIVE_INFINITY;
        for (int step = 0; step <= 16; step++) {
            result = Math.min(result, contrast(fg, mix(start, end, step / 16f)));
        }
        return result;
    }

    private static boolean supportsReadableText(int start, int end) {
        return Math.max(minimumContrast(rgb(0, 0, 0), start, end), minimumContrast(rgb(255, 255, 255), start, end)) >= 4.5;
    }

    // ---------------------------------------------------------------- палитра
    private static int theme(int key, Theme.ResourcesProvider rp, int fallback) {
        try {
            return opaque(Theme.getColor(key, rp));
        } catch (Throwable e) {
            return fallback;
        }
    }

    public static boolean isDark(Theme.ResourcesProvider rp) {
        try {
            return Theme.isCurrentThemeDark();
        } catch (Throwable e) {
            return lum(theme(Theme.key_windowBackgroundWhite, rp, rgb(30, 30, 30))) < 128;
        }
    }

    public static Colors compute(Theme.ResourcesProvider rp) {
        boolean dark = isDark(rp);
        int surface = theme(Theme.key_windowBackgroundWhite, rp, dark ? rgb(17, 21, 19) : rgb(255, 255, 255));
        int onSurface = theme(Theme.key_windowBackgroundWhiteBlackText, rp, dark ? rgb(225, 227, 224) : rgb(34, 36, 35));
        int blue = theme(Theme.key_windowBackgroundWhiteBlueText, rp, onSurface);

        Integer accentOv = FloatingDockConfig.parseHex(FloatingDockConfig.str("accent_color"));
        Integer barOv = FloatingDockConfig.parseHex(FloatingDockConfig.str("bar_color"));
        float tint = Math.max(0, Math.min(60, FloatingDockConfig.num("tint"))) / 100f;

        // The default dock belongs to the same family as the header controls, not
        // the page background or the unrelated translucent stock tab bar.
        int headerStyle = ChatHeaderUiHelper.getHeaderStyle();
        int headerSurface = opaque(ChatHeaderUiHelper.getHeaderButtonFillColor(rp, headerStyle));
        int headerInk = androidx.core.graphics.ColorUtils.compositeColors(
                ChatHeaderUiHelper.getHeaderButtonIconColor(rp, headerStyle), headerSurface);
        int positiveFill = opaque(ChatHeaderUiHelper.getHeaderPositiveFillColor(rp, headerStyle));
        int positiveInk = androidx.core.graphics.ColorUtils.compositeColors(
                ChatHeaderUiHelper.getHeaderPositiveIconColor(rp, headerStyle), positiveFill);
        int themeAccent = theme(Theme.key_glass_tabSelectedText, rp, blue);
        boolean hasPositive = positiveFill != headerSurface;
        boolean customBase = barOv != null || accentOv != null || tint > 0;
        boolean filledIndicator = FloatingDockConfig.num("indicator_style") == 0;
        int container = barOv != null ? barOv : headerSurface;
        int sel = accentOv != null ? accentOv
                : customBase ? themeAccent
                : hasPositive ? filledIndicator ? positiveInk : positiveFill : onSurface;
        int unsel = barOv != null ? theme(Theme.key_glass_tabUnselected, rp, mix(onSurface, surface, .18f))
                : headerInk;
        if (barOv == null && tint > 0) container = mix(container, sel, tint);

        // Accent-bearing Studio controls supply their exact positive fill. The
        // other header styles use a related tonal surface for the selected tab.
        // An explicitly customized bar or accent keeps its original color logic.
        int indBase = customBase
                ? accentOv != null ? sel : theme(Theme.key_glass_tabSelected, rp, sel)
                : headerInk;
        int indicator = !customBase && hasPositive && filledIndicator
                ? positiveFill : mix(container, indBase, dark ? .23f : .14f);
        Integer indOv = FloatingDockConfig.parseHex(FloatingDockConfig.str("indicator_color"));
        if (indOv != null) {
            indicator = indOv;
        }
        Integer inactiveOv = FloatingDockConfig.parseHex(FloatingDockConfig.str("inactive_color"));
        if (inactiveOv != null) {
            unsel = inactiveOv;
        }
        boolean gradient = FloatingDockConfig.num("bar_gradient") != 0;
        Integer endOverride = FloatingDockConfig.parseHex(FloatingDockConfig.str("bar_color_end"));
        int end = gradient ? endOverride != null ? endOverride : mix(container, sel, .18f) : container;
        if (FloatingDockConfig.bool("auto_contrast")) {
            float fill = FloatingDockConfig.num("indicator_style") == 0
                    ? FloatingDockConfig.num("indicator_opacity") / 100f : 0f;
            int selectedStart = mix(container, indicator, fill);
            int selectedEnd = mix(end, indicator, fill);
            int originalEnd = end;
            for (int step = 1; step <= 20 && (!supportsReadableText(container, end)
                    || !supportsReadableText(selectedStart, selectedEnd)); step++) {
                end = mix(originalEnd, container, step / 20f);
                selectedEnd = mix(end, indicator, fill);
            }
            sel = readable(sel, selectedStart, selectedEnd);
            unsel = readable(unsel, container, end);
        }
        Integer borderOv = FloatingDockConfig.parseHex(FloatingDockConfig.str("border_color"));
        int border = borderOv != null ? borderOv : mix(container, unsel, 0.35f);
        int badge = theme(Theme.key_chats_unreadCounter, rp, sel);
        int badgeText = theme(Theme.key_chats_unreadCounterText, rp, rgb(255, 255, 255));
        Integer customBadge = FloatingDockConfig.parseHex(FloatingDockConfig.str("badge_color"));
        Integer customText = FloatingDockConfig.parseHex(FloatingDockConfig.str("badge_text_color"));
        if (customBadge != null) badge = customBadge;
        if (customText != null) badgeText = customText;

        Colors c = new Colors();
        c.bar = container;
        c.barEnd = end;
        c.indicator = indicator;
        c.sel = sel;
        c.unsel = unsel;
        c.border = border;
        c.badge = badge;
        c.badgeText = readable(badgeText, badge);
        // Accent mode means a colored search button, not the ink on a positive button.
        c.searchAccent = customBase ? sel : hasPositive ? positiveFill : themeAccent;
        return c;
    }

    // ---------------------------------------------------------------- фоны
    public static GradientDrawable pill(int color, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(opaque(color));
        d.setCornerRadius(radiusPx > 0 ? radiusPx : 5000f);
        return d;
    }

    public static GradientDrawable barBackground(Colors colors) {
        GradientDrawable bg = pill(colors.bar, dp(FloatingDockConfig.num("bar_radius")));
        int gradient = FloatingDockConfig.num("bar_gradient");
        if (gradient != 0) {
            bg.setOrientation(gradient == 1 ? GradientDrawable.Orientation.LEFT_RIGHT
                    : gradient == 2 ? GradientDrawable.Orientation.TL_BR : GradientDrawable.Orientation.TOP_BOTTOM);
            bg.setColors(new int[]{opaque(colors.bar), opaque(colors.barEnd)});
        }
        bg.setAlpha(Math.round(255 * FloatingDockConfig.num("bar_opacity") / 100f));
        bg.setStroke(dp(FloatingDockConfig.num("border_width")), opaque(colors.border));
        return bg;
    }

    /** Возвращает {фон, иконка}. */
    public static int[] searchPalette(Colors colors) {
        int mode = FloatingDockConfig.num("search_color_mode");
        if (mode == 0) {
            return new int[]{colors.bar, colors.unsel};
        }
        int background, foreground;
        if (mode == 1) {
            background = colors.searchAccent;
            foreground = rgb(255, 255, 255);
        } else {
            Integer bg = FloatingDockConfig.parseHex(FloatingDockConfig.str("search_background"));
            Integer fg = FloatingDockConfig.parseHex(FloatingDockConfig.str("search_icon_color"));
            background = bg != null ? bg : colors.indicator;
            foreground = fg != null ? fg : colors.sel;
        }
        if (FloatingDockConfig.bool("auto_contrast")) {
            foreground = readable(foreground, background);
        }
        return new int[]{background, foreground};
    }

    public static float searchCornerRadius(int size, int shape) {
        if (shape < 0) {
            shape = FloatingDockConfig.num("search_shape");
        }
        if (shape == 0) {
            return size / 2f;
        }
        if (shape == 1) {
            return Math.min(size / 2f, dp(16));
        }
        if (shape == 2) {
            return 0f;
        }
        if (shape > 4) {
            return size / 2f;
        }
        int radius = shape == 3 ? FloatingDockConfig.num("bar_radius") : FloatingDockConfig.num("search_radius");
        return shape == 3 && radius == 0 ? size / 2f : Math.min(size / 2f, dp(radius));
    }

    /** shape < 0 — взять форму из настроек. */
    public static Drawable searchShapeDrawable(int color, int size, int shape, int borderWidth, int borderColor) {
        if (shape < 0) {
            shape = FloatingDockConfig.num("search_shape");
        }
        if (shape >= 0 && shape < FloatingDockIcons.SEARCH_SHAPES.length
                && FloatingDockIcons.SEARCH_SHAPES[shape].path != null) {
            try {
                Path path = FloatingDockIcons.buildPath(FloatingDockIcons.SEARCH_SHAPES[shape].path);
                float inset = Math.max(0.5f, borderWidth / 2f);
                float scale = Math.max(1f, size - 2 * inset) / 100f;
                Matrix matrix = new Matrix();
                matrix.setScale(scale, scale);
                matrix.postTranslate(inset, inset);
                path.transform(matrix);
                ShapeDrawable fill = new ShapeDrawable(new PathShape(path, size, size));
                fill.getPaint().setAntiAlias(true);
                fill.getPaint().setColor(opaque(color));
                if (borderWidth > 0) {
                    ShapeDrawable stroke = new ShapeDrawable(new PathShape(path, size, size));
                    Paint paint = stroke.getPaint();
                    paint.setAntiAlias(true);
                    paint.setColor(opaque(borderColor));
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(borderWidth);
                    return new LayerDrawable(new Drawable[]{fill, stroke});
                }
                return fill;
            } catch (Throwable e) {
                shape = 0;
            }
        }
        GradientDrawable bg = pill(color, 0);
        bg.setCornerRadius(searchCornerRadius(size, shape));
        bg.setStroke(borderWidth, opaque(borderColor));
        return bg;
    }

    public static Drawable searchBackground(Colors colors, int size, int shape) {
        int[] palette = searchPalette(colors);
        int border = FloatingDockConfig.num("search_border_width");
        int opacity = FloatingDockConfig.num("search_opacity");
        Integer outline = FloatingDockConfig.parseHex(FloatingDockConfig.str("search_border_color"));
        Drawable bg = searchShapeDrawable(palette[0], size, shape,
                dp(border < 0 ? FloatingDockConfig.num("border_width") : border), outline == null ? colors.border : outline);
        bg.setAlpha(Math.round(255 * (opacity == 0 ? FloatingDockConfig.num("bar_opacity") : opacity) / 100f));
        return bg;
    }

    public static int searchIconSize(int size, int shape) {
        if (shape < 0) {
            shape = FloatingDockConfig.num("search_shape");
        }
        int custom = FloatingDockConfig.num("search_icon_dp");
        int requested = dp(custom > 0 ? custom : FloatingDockConfig.num("icon_size"));
        float fraction = shape == 12 ? 0.40f : 0.48f; // у сердца меньше места в нижних углах
        return shape > 4 ? Math.min(requested, (int) (size * fraction)) : requested;
    }

    public static void searchFeedback(View view, Colors colors, int size, int shape) {
        final int foreground = searchPalette(colors)[1];
        final int s = shape;
        touchFeedback(view, foreground, searchCornerRadius(size, shape),
                () -> searchShapeDrawable(foreground, size, s, 0, foreground),
                !MaterialMotion.enabled() || !FloatingDockConfig.bool("animations") || FloatingDockConfig.num("animation_ms") == 0);
    }

    public interface DrawableFactory {
        Drawable create();
    }

    /**
     * Подсветка нажатия без Ripple (на части прошивок Patterned Ripple падает в getColorForState()
     * уже во время draw()): обычные состояния pressed / focused.
     */
    public static void touchFeedback(View view, int color, float radius, DrawableFactory factory, boolean pressed) {
        try {
            view.setForeground(null);
            StateListDrawable states = new StateListDrawable();
            int[][] spec = {{android.R.attr.state_pressed, 45}, {android.R.attr.state_focused, 28}};
            for (int[] s : spec) {
                if (s[0] == android.R.attr.state_pressed && !pressed) {
                    continue;
                }
                Drawable highlight;
                if (factory != null) {
                    highlight = factory.create();
                } else {
                    GradientDrawable gd = pill(color, 0);
                    gd.setCornerRadius(radius);
                    highlight = gd;
                }
                highlight.setAlpha(s[1]);
                states.addState(new int[]{android.R.attr.state_enabled, s[0]}, highlight);
            }
            states.addState(new int[]{}, new ColorDrawable(0));
            view.setForeground(states);
        } catch (Throwable e) {
            try {
                view.setForeground(null);
            } catch (Throwable ignore) {
            }
        }
    }

    public static void touchFeedback(View view, int color, float radius, boolean pressed) {
        touchFeedback(view, color, radius, null, pressed);
    }
}
