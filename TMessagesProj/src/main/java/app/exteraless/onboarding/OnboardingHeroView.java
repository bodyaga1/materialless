package app.exteraless.onboarding;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

import app.exteraless.player.PlayerColors;
import app.exteraless.settingslist.ExpressiveStyle;

/**
 * Bloom artwork for the first-run journey. This is a decorative composition,
 * never an interactive control, an account preview or a claim that setup has succeeded.
 * The host owns the page motion, so there is no continuously animated Canvas.
 */
public final class OnboardingHeroView extends View {
    public static final int WELCOME = 0, APPEARANCE = 1, PLUGINS = 2, READY = 3;
    private static final float WIDTH = 352f;
    private static final float WELCOME_HEIGHT = 196f, APPEARANCE_HEIGHT = 176f,
            PLUGINS_HEIGHT = 128f, READY_HEIGHT = 144f;
    private final Theme.ResourcesProvider provider;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), clipping = new Path();
    private final Drawable brandMark;
    private ExpressiveStyle style;
    private PlayerColors palette;
    private LinearGradient backdrop;
    private int scene = WELCOME, previewAccent;
    private boolean expressive = true, dock = false, cards = true;

    public OnboardingHeroView(Context context, Theme.ResourcesProvider provider) {
        super(context);
        this.provider = provider;
        // The shipped flower/plane artwork stays upright, with its original cream ink.
        brandMark = context.getDrawable(R.drawable.logo_flower_transparent).mutate();
        brandMark.setFilterBitmap(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setFocusable(false);
        refreshTheme();
    }

    private float logicalHeight() {
        switch (scene) {
            case APPEARANCE: return APPEARANCE_HEIGHT;
            case PLUGINS: return PLUGINS_HEIGHT;
            case READY: return READY_HEIGHT;
            default: return WELCOME_HEIGHT;
        }
    }

    public void refreshTheme() {
        style = new ExpressiveStyle(provider);
        rebuildBackdrop();
        invalidate();
    }

    /** Derive the hero from the actual theme palette (Monet when available). */
    private void rebuildBackdrop() {
        palette = previewAccent == 0 ? PlayerColors.fromTheme(provider)
                : PlayerColors.fromSeed(previewAccent | 0xff000000, style.dark);
        int start = mix(style.canvas, palette.primaryContainer, style.dark ? .42f : .52f);
        int end = mix(style.surface, palette.secondaryContainer, .26f);
        backdrop = new LinearGradient(0, 0, WIDTH, logicalHeight(), start, end, Shader.TileMode.CLAMP);
        clipping.reset();
        clipping.addRoundRect(0, 0, WIDTH, logicalHeight(), 30, 30, Path.Direction.CW);
    }

    public void setScene(int value) {
        int next = Math.max(WELCOME, Math.min(READY, value));
        if (scene == next) return;
        scene = next;
        rebuildBackdrop();
        requestLayout();
        invalidate();
    }

    /** An optional illustration can follow a local preview; the real draft stays in the host. */
    public void setPreview(int accent, boolean expressive, boolean dock, boolean cards) {
        if (previewAccent == accent && this.expressive == expressive && this.dock == dock && this.cards == cards) return;
        boolean accentChanged = previewAccent != accent;
        previewAccent = accent;
        this.expressive = expressive;
        this.dock = dock;
        this.cards = cards;
        if (accentChanged) rebuildBackdrop();
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        animate().cancel();
        setAlpha(1f);
        setTranslationY(0f);
        super.onDetachedFromWindow();
    }

    @Override protected void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        refreshTheme();
        requestLayout();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refreshTheme();
    }

    @Override public void onRtlPropertiesChanged(int layoutDirection) {
        super.onRtlPropertiesChanged(layoutDirection);
        invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = resolveSize(AndroidUtilities.dp((int) WIDTH), widthSpec);
        float designHeight = logicalHeight();
        int maxHeightDp = (int) designHeight;
        if (scene == WELCOME) {
            int windowHeight = getResources().getConfiguration().screenHeightDp;
            if (windowHeight > 0 && windowHeight < 480) maxHeightDp = 132;
            else if (windowHeight > 0 && windowHeight < 600) maxHeightDp = 176;
        }
        int h = resolveSize(Math.min(AndroidUtilities.dp(maxHeightDp),
                Math.round(w * designHeight / WIDTH)), heightSpec);
        setMeasuredDimension(w, h);
    }

    private static int mix(int from, int to, float weight) {
        return ExpressiveStyle.mix(from, to, weight) | 0xff000000;
    }

    private void solid(int color) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
    }

    private void round(Canvas c, float l, float t, float r, float b, float radius, int color) {
        solid(color);
        c.drawRoundRect(l, t, r, b, radius, radius, p);
    }

    /** Alternating corner sizes give the bloom its expressive, almost petal-like outline. */
    private void bloomShape(Canvas c, float l, float t, float r, float b, float large, float small, int color) {
        path.reset();
        path.moveTo(l + large, t);
        path.lineTo(r - small, t);
        path.quadTo(r, t, r, t + small);
        path.lineTo(r, b - large);
        path.quadTo(r, b, r - large, b);
        path.lineTo(l + small, b);
        path.quadTo(l, b, l, b - small);
        path.lineTo(l, t + large);
        path.quadTo(l, t, l + large, t);
        path.close();
        solid(color);
        c.drawPath(path, p);
    }

    private void circle(Canvas c, float x, float y, float radius, int color) {
        solid(color);
        c.drawCircle(x, y, radius, p);
    }

    private void line(Canvas c, float x1, float y1, float x2, float y2, float width, int color) {
        solid(color);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(width);
        c.drawLine(x1, y1, x2, y2, p);
    }

    private void check(Canvas c, float x, float y, float scale, int color) {
        line(c, x - 8 * scale, y, x - 2 * scale, y + 6 * scale, 2.8f * scale, color);
        line(c, x - 2 * scale, y + 6 * scale, x + 10 * scale, y - 8 * scale, 2.8f * scale, color);
    }

    private void rail(Canvas c, float x, float y, float w, float h, int color) {
        round(c, x, y, x + w, y + h, h / 2, color);
    }

    private boolean rtl() {
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
    }

    /** Mirror layout geometry, never the logo or the actual meaning of a glyph. */
    private int beginLayout(Canvas c, boolean rtl) {
        int save = c.save();
        if (rtl) {
            c.translate(WIDTH, 0);
            c.scale(-1f, 1f);
        }
        return save;
    }

    private int logicalStart(int left, int width, boolean rtl) {
        return rtl ? (int) WIDTH - left - width : left;
    }

    private int brandTile() {
        // The authentic cream logo needs a rich neutral, not a tinted bitmap.
        return mix(0xff17171b, palette.primary, .10f);
    }

    private void flower(Canvas c, int left, int top, int size) {
        brandMark.setBounds(left, top, left + size, top + size);
        brandMark.draw(c);
    }

    private void bubble(Canvas c, float l, float t, float r, float b, boolean outgoing, int color) {
        round(c, l, t, r, b, 20, color);
        path.reset();
        if (outgoing) {
            path.moveTo(r - 20, b - 5);
            path.quadTo(r - 8, b + 5, r + 2, b + 1);
            path.quadTo(r - 2, b - 5, r - 2, b - 19);
        } else {
            path.moveTo(l + 20, b - 5);
            path.quadTo(l + 8, b + 5, l - 2, b + 1);
            path.quadTo(l + 2, b - 5, l + 2, b - 19);
        }
        path.close();
        solid(color);
        c.drawPath(path, p);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (getWidth() <= 0 || getHeight() <= 0) return;
        final float height = logicalHeight();
        float scale = Math.min(getWidth() / WIDTH, getHeight() / height);
        int save = c.save();
        c.translate((getWidth() - WIDTH * scale) / 2f, (getHeight() - height * scale) / 2f);
        c.scale(scale, scale);
        c.clipPath(clipping);
        solid(style.hero);
        p.setShader(backdrop);
        c.drawRect(0, 0, WIDTH, height, p);
        p.setShader(null);
        switch (scene) {
            case APPEARANCE: drawAppearance(c); break;
            case PLUGINS: drawPlugins(c); break;
            case READY: drawReady(c); break;
            default: drawWelcome(c); break;
        }
        c.restoreToCount(save);
    }

    /** A soft scalloped medallion. The authentic mark is drawn over it, never tinted or mirrored. */
    private void seal(Canvas c, float cx, float cy, float radius, int color) {
        path.reset();
        for (int i = 0; i <= 96; i++) {
            double angle = Math.PI * 2 * i / 96 - Math.PI / 2;
            float r = radius * (1f + .065f * (float) Math.cos(8 * angle));
            float x = cx + r * (float) Math.cos(angle), y = cy + r * (float) Math.sin(angle);
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        solid(color);
        c.drawPath(path, p);
    }

    private void sparkle(Canvas c, float x, float y, float size, int color) {
        path.reset();
        path.moveTo(x, y - size);
        path.quadTo(x + 1, y - 1, x + size, y);
        path.quadTo(x + 1, y + 1, x, y + size);
        path.quadTo(x - 1, y + 1, x - size, y);
        path.quadTo(x - 1, y - 1, x, y - size);
        path.close();
        solid(color);
        c.drawPath(path, p);
    }

    private void drawWelcome(Canvas c) {
        // A layered, theme-coloured seal and two recognizable conversation cards,
        // with the original cream flower/plane as the focal point.
        boolean rtl = rtl();
        int save = beginLayout(c, rtl);
        bloomShape(c, 9, 8, 201, 188, 58, 24,
                mix(palette.primaryContainer, palette.secondaryContainer, .35f));
        seal(c, 98, 102, 80, mix(palette.primary, brandTile(), .34f));
        seal(c, 98, 96, 80, palette.primary);
        seal(c, 98, 96, 70, brandTile());

        // Large, contrasting incoming and outgoing bubbles. No miniature phone
        // controls or navigation dock are assumed on the welcome screen.
        bubble(c, 166, 25, 333, 89, false, palette.surfaceHigh);
        circle(c, 183, 47, 8, palette.secondaryContainer);
        rail(c, 196, 41, 101, 5, palette.onSurface);
        rail(c, 196, 55, 62, 4, palette.onSurfaceVariant);
        rail(c, 181, 70, 43, 4, palette.outlineVariant);

        bubble(c, 183, 108, 338, 172, true, palette.primaryContainer);
        rail(c, 200, 125, 108, 5, palette.onPrimaryContainer);
        rail(c, 200, 139, 66, 4, palette.onPrimaryContainer);
        sparkle(c, 191, 11, 6, palette.primary);
        sparkle(c, 165, 177, 7, palette.primary);
        c.restoreToCount(save);

        flower(c, logicalStart(39, 118, rtl), 37, 118);
        // Read receipt belongs only to the abstract conversation; the glyph is
        // not mirrored or reused as an import/setup success indication.
        check(c, rtl ? WIDTH - 313 : 313, 155, .67f, palette.onPrimaryContainer);
    }

    private void drawAppearance(Canvas c) {
        // A quiet decorative fallback for this scene. The host's interactive,
        // staged preview renders actual selections elsewhere. A dock appears
        // here only if the caller explicitly requests it via setPreview.
        boolean rtl = rtl();
        int save = beginLayout(c, rtl);
        round(c, 34, 15, 318, 161, 27, palette.surface);
        rail(c, 50, 28, 65, 7, palette.onSurface);
        for (int i = 0; i < 2; i++) {
            float y = 44 + i * 44;
            if (cards) round(c, 47, y, 305, y + 39, expressive ? 17 : 10, palette.surfaceHigh);
            else line(c, 87, y + 39, 300, y + 39, 1, palette.outlineVariant);
            circle(c, 67, y + 19, 13, i == 0 ? palette.primaryContainer : palette.secondaryContainer);
            rail(c, 88, y + 11, 76 - i * 18, 5, palette.onSurface);
            rail(c, 88, y + 23, 112 - i * 19, 4, palette.onSurfaceVariant);
        }
        if (dock) {
            round(c, 102, 137, 250, 155, 9, palette.secondaryContainer);
            for (int i = 0; i < 3; i++) circle(c, 128 + i * 48, 146, 3.5f,
                    i == 0 ? palette.primary : palette.onSecondaryContainer);
        }
        c.restoreToCount(save);
    }

    private void document(Canvas c, float x, float y, int fill, int ink) {
        // A document silhouette, not a selected/imported file or a fake switch.
        path.reset();
        path.moveTo(x + 14, y);
        path.lineTo(x + 54, y);
        path.lineTo(x + 80, y + 26);
        path.lineTo(x + 80, y + 76);
        path.quadTo(x + 80, y + 88, x + 68, y + 88);
        path.lineTo(x + 12, y + 88);
        path.quadTo(x, y + 88, x, y + 76);
        path.lineTo(x, y + 14);
        path.quadTo(x, y, x + 14, y);
        path.close();
        solid(fill);
        c.drawPath(path, p);

        path.reset();
        path.moveTo(x + 54, y);
        path.lineTo(x + 80, y + 26);
        path.lineTo(x + 62, y + 26);
        path.quadTo(x + 54, y + 26, x + 54, y + 18);
        path.close();
        solid(mix(fill, ink, .18f));
        c.drawPath(path, p);
        rail(c, x + 15, y + 42, 48, 4, ink);
        rail(c, x + 15, y + 54, 37, 3, mix(ink, fill, .35f));
    }

    private void drawPlugins(Canvas c) {
        // Optional transfer, not success. Trust/disclosure, picker and status
        // remain real native controls in the host, before this small illustration.
        boolean rtl = rtl();
        int save = beginLayout(c, rtl);
        document(c, 34, 15, palette.secondaryContainer, palette.onSecondaryContainer);
        document(c, 56, 23, palette.surfaceHigh, palette.onSurface);
        line(c, 154, 64, 193, 64, 3.4f, palette.onSurfaceVariant);
        line(c, 182, 53, 193, 64, 3.4f, palette.onSurfaceVariant);
        line(c, 182, 75, 193, 64, 3.4f, palette.onSurfaceVariant);
        bloomShape(c, 214, 10, 328, 118, 34, 22, palette.primaryContainer);
        bloomShape(c, 224, 18, 320, 110, 30, 19, brandTile());
        c.restoreToCount(save);
        flower(c, logicalStart(237, 70, rtl), 29, 70);
    }

    private void drawReady(Canvas c) {
        // A subdued return to the brand before/after review, never a success seal.
        bloomShape(c, 110, 8, 242, 136, 42, 22, palette.primaryContainer);
        bloomShape(c, 122, 18, 230, 126, 35, 24, brandTile());
        flower(c, 138, 34, 76);
    }
}
