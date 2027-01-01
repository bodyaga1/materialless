package app.exteraless.appearance;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.TargetApi;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.TextPaint;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.utils.glass.GlassEngine;
import org.telegram.utils.glass.source.GlassSourceRenderNode;

import app.exteraless.settingslist.ExpressiveStyle;
import tw.nekomimi.nekogram.ui.icons.IconsResources;

/**
 * Local chat sample shared by the appearance pickers. No live chat or screen is captured.
 * The glass is Telegram's own drawable over this local scene, with the same plate tint/radii
 * and runtime capability fallback as the real chat.
 */
final class AppearancePreviewScene {
    private static final float[] MESSAGE_ROWS = {.16f, .43f, .70f, .93f};
    private final Theme.ResourcesProvider provider;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgeMask = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int edgeTop = -1, edgeBottom = -1;
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path mask = new Path();
    private final float[] corners = new float[8];

    private int width, height, wallpaper, incoming, outgoing;
    private NativeGlass nativeGlass;
    private boolean glassFailed;

    AppearancePreviewScene(Theme.ResourcesProvider provider) {
        this.provider = provider;
        textPaint.setTypeface(AndroidUtilities.regular());
        edgeMask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    static Drawable icon(Context context, int id) {
        // This is the same pack-aware IconsResources route used by ChatActivityEnterView.
        Resources resources = context.getResources();
        if (!(resources instanceof IconsResources)) resources = new IconsResources(resources);
        return resources.getDrawable(id, context.getTheme()).mutate();
    }

    static boolean blurAvailable() {
        return Build.VERSION.SDK_INT >= 31 && GlassEngine.getCurrentGlassSettings().isBlurEnabled;
    }

    static boolean liquidAvailable() {
        return Build.VERSION.SDK_INT >= 33 && blurAvailable() && GlassEngine.getCurrentGlassSettings().isLiquidGlassEnabled;
    }

    static int effectiveStyle(int style, boolean liquidAvailable) {
        return style == PlateStyle.LIQUID && !liquidAvailable ? PlateStyle.FROST : style;
    }

    void drawBackdrop(Canvas canvas, int w, int h) {
        int base = Theme.getColor(Theme.key_chat_wallpaper, provider);
        if (Color.alpha(base) == 0) base = Theme.getColor(Theme.key_windowBackgroundGray, provider);
        base |= Color.BLACK;
        int in = Theme.getColor(Theme.key_chat_inBubble, provider) | Color.BLACK;
        int out = Theme.getColor(Theme.key_chat_outBubble, provider) | Color.BLACK;
        if (width != w || height != h || wallpaper != base || incoming != in || outgoing != out) {
            width = w;
            height = h;
            wallpaper = base;
            incoming = in;
            outgoing = out;
            if (nativeGlass != null) {
                try {
                    nativeGlass.capture();
                } catch (RuntimeException e) {
                    nativeGlass = null;
                    glassFailed = true;
                    FileLog.e(e);
                }
            }
        }
        drawScene(canvas);
    }

    private void drawScene(Canvas canvas) {
        if (width <= 0 || height <= 0) return;
        canvas.drawColor(wallpaper);
        // Message silhouettes extend underneath both plates, so blur/refraction is observable.
        // They are invented sample bubbles, never the owner's messages.
        float bubbleHeight = Math.min(dp(30), height * .32f);
        for (int i = 0; i < MESSAGE_ROWS.length; i++) {
            boolean sent = (i & 1) != 0;
            float left = sent ? width * .40f : width * .07f;
            float right = sent ? width * .93f : width * .65f;
            float y = height * MESSAGE_ROWS[i];
            int fill = sent ? outgoing : incoming;
            pill(canvas, left, y - bubbleHeight / 2f, right, y + bubbleHeight / 2f,
                    Math.min(dp(12), bubbleHeight / 2f), fill);
            int ink = ExpressiveStyle.ink(fill);
            float line = Math.min(dp(3), bubbleHeight / 7f);
            int muted = ExpressiveStyle.mix(fill, ink, .38f);
            pill(canvas, left + dp(9), y - line - dp(2), right - dp(18), y - dp(2), line / 2f, muted);
            pill(canvas, left + dp(9), y + dp(3), left + (right - left) * .55f, y + dp(3) + line,
                    line / 2f, muted);
        }
    }

    void drawPlate(Canvas canvas, int l, int t, int r, int b, float topRadius, float bottomRadius,
                   int requestedMode, int surface, int opacity, boolean blur, boolean header) {
        if (r <= l || b <= t) return;
        int mode = effectiveStyle(requestedMode, liquidAvailable());
        float limit = Math.min(r - l, b - t) / 2f;
        float top = Math.min(topRadius, limit), bottom = Math.min(bottomRadius, limit);
        rect.set(l, t, r, b);
        corners[0] = corners[1] = corners[2] = corners[3] = top;
        corners[4] = corners[5] = corners[6] = corners[7] = bottom;
        mask.rewind();
        mask.addRoundRect(rect, corners, Path.Direction.CW);
        boolean drawn = false;
        int save = canvas.save();
        try {
            canvas.clipPath(mask);
            drawn = blur && drawNativeBlur(canvas, l, t, r, b, top, bottom, mode, header);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(PlateStyle.tint(mode, surface, Theme.getColor(Theme.key_featuredStickers_addButton), opacity, drawn));
            canvas.drawPath(mask, paint);
            if (mode != PlateStyle.CLASSIC) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(AndroidUtilities.dpf2(mode == PlateStyle.LIQUID ? 1.6f : 1f));
                paint.setColor((Theme.isCurrentThemeDark() ? Color.WHITE : Color.BLACK) & 0x00ffffff
                        | (mode == PlateStyle.LIQUID ? 72 : 32) << 24);
                canvas.drawPath(mask, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        } finally {
            canvas.restoreToCount(save);
        }
    }

    /** The lower edge blur remains a separate visual control when the common backdrop is off. */
    void drawEdgeBlur(Canvas canvas, int l, int t, int r, int b, boolean blur) {
        if (r <= l || b <= t) return;
        int layer = canvas.saveLayer(l, t, r, b, null);
        try {
            if (blur) drawNativeBlur(canvas, l, t, r, b, 0, 0, PlateStyle.FROST, false);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Theme.isCurrentThemeDark() ? 0x29000000 : 0x10ffffff);
            canvas.drawRect(l, t, r, b, paint);
            if (edgeTop != t || edgeBottom != b) {
                edgeTop = t;
                edgeBottom = b;
                edgeMask.setShader(new LinearGradient(0, t, 0, b,
                        new int[]{0x00000000, 0x20000000, 0x99000000, 0xf0000000, 0xff000000},
                        new float[]{0f, .18f, .40f, .65f, 1f}, Shader.TileMode.CLAMP));
            }
            canvas.drawRect(l, t, r, b, edgeMask);
        } finally {
            canvas.restoreToCount(layer);
        }
    }

    private boolean drawNativeBlur(Canvas canvas, int l, int t, int r, int b,
                                   float top, float bottom, int mode, boolean header) {
        if (!blurAvailable() || !canvas.isHardwareAccelerated() || glassFailed || width <= 0 || height <= 0) return false;
        int save = canvas.save();
        try {
            if (nativeGlass == null) nativeGlass = new NativeGlass();
            return nativeGlass.draw(canvas, l, t, r, b, top, bottom, mode, header);
        } catch (RuntimeException e) {
            // Same solid fallback as a real plate if the platform renderer is unavailable.
            nativeGlass = null;
            glassFailed = true;
            FileLog.e(e);
            return false;
        } finally {
            canvas.restoreToCount(save);
        }
    }

    void release() {
        // Native drawables and their render nodes belong to this short-lived preview only.
        nativeGlass = null;
    }

    void pill(Canvas canvas, float l, float t, float r, float b, float radius, int color) {
        if (r <= l || b <= t) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawRoundRect(l, t, r, b, radius, radius, paint);
    }

    void drawIcon(Canvas canvas, Drawable icon, float x, float y, float size, int tint, int alpha) {
        int half = Math.max(1, Math.round(size / 2f));
        int cx = Math.round(x), cy = Math.round(y);
        icon.setBounds(cx - half, cy - half, cx + half, cy + half);
        icon.setTint(tint);
        icon.setAlpha(alpha);
        icon.draw(canvas);
        icon.setAlpha(255);
    }

    void label(Canvas canvas, CharSequence label, float l, float r, float cy, float size, int color, boolean center, boolean rtl) {
        if (r <= l) return;
        textPaint.setTextSize(size);
        textPaint.setColor(color);
        textPaint.setTextAlign(center ? Paint.Align.CENTER : rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
        CharSequence shortLabel = TextUtils.ellipsize(label, textPaint, r - l, TextUtils.TruncateAt.END);
        canvas.drawText(shortLabel.toString(), center ? (l + r) / 2f : rtl ? r : l,
                cy - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint);
    }

    @TargetApi(31)
    private final class NativeGlass {
        private final GlassSourceRenderNode source = new GlassSourceRenderNode((canvas, l, t, r, b) -> drawScene(canvas));
        private final BlurredBackgroundDrawable[] plates = {source.createDrawable(), source.createDrawable()};
        private final int[] modes = {-1, -1};
        private final float[] lastTop = {-1, -1}, lastBottom = {-1, -1};

        NativeGlass() {
            BlurredBackgroundColorProvider clear = new BlurredBackgroundColorProvider() {
                @Override public int getShadowColor() { return 0; }
                @Override public int getBackgroundColor() { return 0; }
                @Override public int getStrokeColorTop() { return 0; }
                @Override public int getStrokeColorBottom() { return 0; }
            };
            for (BlurredBackgroundDrawable plate : plates) {
                plate.setColorProvider(clear);
                plate.setShadowAlpha(0f);
            }
            source.setBlur(AndroidUtilities.dpf2(8));
            capture();
        }

        void capture() {
            if (width <= 0 || height <= 0) return;
            Canvas recording = source.beginRecording(width, height);
            try {
                drawScene(recording);
            } finally {
                source.endRecording();
            }
            source.invalidateDisplayListForDrawables();
        }

        boolean draw(Canvas canvas, int l, int t, int r, int b, float top, float bottom, int mode, boolean header) {
            int index = header ? 0 : 1;
            BlurredBackgroundDrawable glass = plates[index];
            if (modes[index] != mode || lastTop[index] != top || lastBottom[index] != bottom) {
                modes[index] = mode;
                lastTop[index] = top;
                lastBottom[index] = bottom;
                glass.setLiquidGlassEffectAllowed(mode == PlateStyle.LIQUID);
                if (mode == PlateStyle.LIQUID) glass.setRadius(top, top, bottom, bottom, false);
                else glass.setRadius(0);
            }
            glass.setBounds(l, t, r, b);
            glass.draw(canvas);
            return glass.shouldHaveDisplayList();
        }
    }
}
