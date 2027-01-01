package app.exteraless.appearance;

import android.annotation.TargetApi;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.utils.glass.GlassEngine;

import app.exteraless.features.BuiltInFeatures;

/** One drawable per plate. Only the user-selected material changes, never the source of another view. */
public final class PlateStyle {
    public static final int CLASSIC = 0, LIQUID = 1, FROST = 2;
    private static final BlurredBackgroundColorProvider CLEAR = new BlurredBackgroundColorProvider() {
        @Override public int getShadowColor() { return 0; }
        @Override public int getBackgroundColor() { return 0; }
        @Override public int getStrokeColorTop() { return 0; }
        @Override public int getStrokeColorBottom() { return 0; }
    };
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final float[] corners = new float[8];
    private BlurredBackgroundDrawable glass;
    private float lastTop = -1, lastBottom = -1;
    private int lastMode = -1;
    private boolean defaultLiquid;

    public static boolean liquid() {
        return BuiltInFeatures.plateStyle() == LIQUID && Build.VERSION.SDK_INT >= 33
                && GlassEngine.getCurrentGlassSettings().isLiquidGlassEnabled
                && GlassEngine.getCurrentGlassSettings().isBlurEnabled;
    }

    public static BlurredBackgroundDrawableViewFactory factory(BlurredBackgroundDrawableViewFactory normal,
                                                               BlurredBackgroundDrawableViewFactory liquid) {
        return BuiltInFeatures.plateStyle() == LIQUID && liquid != null ? liquid : normal;
    }

    public static Drawable header(View host, BlurredBackgroundDrawableViewFactory factory, Theme.ResourcesProvider colors) {
        PlateStyle plate = new PlateStyle(host, factory);
        return new Drawable() {
            private int alpha = 255;
            @Override public void draw(Canvas canvas) {
                final boolean surface = BuiltInFeatures.headerSurface();
                final boolean blur = BuiltInFeatures.headerPlateBlur();
                if (alpha == 0 || !surface && (!blur || factory == null)) return;
                int save = alpha < 255 ? canvas.saveLayerAlpha(getBounds().left, getBounds().top,
                        getBounds().right, getBounds().bottom, alpha) : -1;
                try {
                    if (factory == null) {
                        // Standalone bars are above the fragment. Fill both corners with the page background.
                        paintCorners(canvas, getBounds(), Theme.getColor(Theme.key_windowBackgroundGray, colors));
                        plate.draw(canvas, getBounds().left, getBounds().top, getBounds().right, getBounds().bottom,
                                0, ChatHeaderUiHelper.getPlateBottomRadius(), Theme.getColor(Theme.key_windowBackgroundWhite, colors), 211, false);
                    } else if (surface) {
                        plate.draw(canvas, getBounds().left, getBounds().top, getBounds().right, getBounds().bottom,
                                0, ChatHeaderUiHelper.getPlateBottomRadius(), Theme.getColor(Theme.key_windowBackgroundWhite, colors), 211, blur);
                    } else {
                        plate.drawEdgeBlur(canvas, getBounds().left, getBounds().top, getBounds().right, getBounds().bottom,
                                false, blur);
                    }
                } finally {
                    if (save != -1) canvas.restoreToCount(save);
                }
            }
            @Override public void setAlpha(int value) { alpha = value; invalidateSelf(); }
            @Override public int getAlpha() { return alpha; }
            @Override public void setColorFilter(ColorFilter filter) {}
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    private static void paintCorners(Canvas canvas, android.graphics.Rect bounds, int color) {
        int save = canvas.save();
        canvas.clipRect(bounds);
        canvas.drawColor(color | 0xff000000);
        canvas.restoreToCount(save);
    }

    public PlateStyle(View host, BlurredBackgroundDrawableViewFactory factory) {
        if (factory == null) return;
        try {
            glass = factory.create(host, CLEAR);
            defaultLiquid = glass.isLiquidGlassEffectAllowed();
            glass.setShadowAlpha(0f);
        } catch (RuntimeException e) {
            glass = null;
            FileLog.e(e);
        }
    }

    public void updateColors() {
        if (glass != null) glass.updateColors();
    }

    static int tint(int mode, int surface, int accent, int opacity, boolean blurred) {
        int color = surface | 0xff000000;
        if (mode == FROST) {
            color = ColorUtils.blendARGB(color, accent | 0xff000000, .125f);
            opacity = 213;
        } else if (mode == LIQUID) {
            opacity = 132;
        }
        return ColorUtils.setAlphaComponent(color, blurred ? Math.max(0, Math.min(255, opacity)) : 255);
    }

    public boolean canDrawBlur(Canvas canvas) {
        return glass != null && Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated()
                && GlassEngine.getCurrentGlassSettings().isBlurEnabled && glass.shouldHaveDisplayList();
    }

    /** Faded chat-edge blur. The source stays visible and there is no plate fill or border. */
    public void drawEdgeBlur(Canvas canvas, int left, int top, int right, int bottom, boolean bottomEdge, boolean blurEnabled) {
        drawEdgeBlur(canvas, left, top, right, bottom, bottomEdge, blurEnabled, 0);
    }

    /** Keep the chat's background blurred through the last pill and fade after it; other plates keep their original mask. */
    public void drawEdgeBlur(Canvas canvas, int left, int top, int right, int bottom, boolean bottomEdge, boolean blurEnabled, int fadeTail) {
        if (right <= left || bottom <= top) return;
        fadeTail = bottomEdge ? 0 : Math.max(0, Math.min(bottom - top, fadeTail));
        int layer = canvas.saveLayer(left, top, right, bottom, null);
        try {
            if (blurEnabled && canDrawBlur(canvas)) {
                if (!edgeBlurConfigured) {
                    glass.setLiquidGlassEffectAllowed(false);
                    glass.setRadius(0);
                    edgeBlurConfigured = true;
                    lastMode = -1;
                }
                glass.setBounds(left, top, right, bottom);
                try {
                    if (edgeBlur == null) edgeBlur = new EdgeBlur();
                    edgeBlur.draw(canvas, glass, left, top, right, bottom);
                } catch (RuntimeException e) {
                    glass = null;
                    edgeBlur = null;
                    FileLog.e(e);
                }
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Theme.isCurrentThemeDark() ? (fadeTail > 0 ? 0x39000000 : 0x29000000)
                    : (fadeTail > 0 ? 0x20ffffff : 0x10ffffff));
            canvas.drawRect(left, top, right, bottom, paint);
            if (edgeMaskTop != top || edgeMaskBottom != bottom
                    || edgeMaskFacesBottom != bottomEdge || edgeMaskFadeTail != fadeTail) {
                edgeMaskTop = top;
                edgeMaskBottom = bottom;
                edgeMaskFacesBottom = bottomEdge;
                edgeMaskFadeTail = fadeTail;
                if (fadeTail > 0) {
                    edgeMask.setShader(new LinearGradient(0, bottom - fadeTail, 0, bottom,
                            new int[]{0xff000000, 0x99000000, 0x00000000},
                            new float[]{0f, .55f, 1f}, Shader.TileMode.CLAMP));
                } else edgeMask.setShader(new LinearGradient(0, top, 0, bottom,
                        bottomEdge ? new int[]{0x00000000, 0x20000000, 0x99000000, 0xf0000000, 0xff000000}
                                : new int[]{0xff000000, 0xf0000000, 0x99000000, 0x20000000, 0x00000000},
                        bottomEdge ? new float[]{0f, .18f, .40f, .65f, 1f} : new float[]{0f, .35f, .60f, .82f, 1f},
                        Shader.TileMode.CLAMP));
            }
            canvas.drawRect(left, top, right, bottom, edgeMask);
        } finally {
            canvas.restoreToCount(layer);
        }
    }

    private EdgeBlur edgeBlur;

    @TargetApi(31)
    private static final class EdgeBlur {
        private final RenderNode node = new RenderNode("Materialless edge blur");

        EdgeBlur() {
            float radius = AndroidUtilities.dpf2(10);
            node.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
        }

        void draw(Canvas canvas, Drawable source, int left, int top, int right, int bottom) {
            node.setPosition(left, top, right, bottom);
            Canvas recording = node.beginRecording();
            try {
                recording.translate(-left, -top);
                source.draw(recording);
            } finally {
                node.endRecording();
            }
            canvas.drawRenderNode(node);
        }
    }

    private int edgeMaskTop, edgeMaskBottom, edgeMaskFadeTail;
    private boolean edgeMaskFacesBottom, edgeBlurConfigured;
    private final Paint edgeMask = new Paint(Paint.ANTI_ALIAS_FLAG);
    {
        edgeMask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    public void draw(Canvas canvas, int l, int t, int r, int b, float topRadius, float bottomRadius,
                     int surface, int opacity, boolean blur) {
        if (r <= l || b <= t) return;
        float limit = Math.min(b - t, r - l) * .5f;
        float top = Math.min(limit, topRadius), bottom = Math.min(limit, bottomRadius);
        int requested = BuiltInFeatures.plateStyle();
        int mode = requested == LIQUID && !liquid() ? FROST : requested;
        if (lastMode != mode || lastTop != top || lastBottom != bottom || rect.left != l || rect.top != t || rect.right != r || rect.bottom != b) {
            rect.set(l, t, r, b);
            corners[0] = corners[1] = corners[2] = corners[3] = top;
            corners[4] = corners[5] = corners[6] = corners[7] = bottom;
            path.rewind();
            path.addRoundRect(rect, corners, Path.Direction.CW);
            if (glass != null) {
                edgeBlurConfigured = false;
                glass.setLiquidGlassEffectAllowed(mode == LIQUID || mode == CLASSIC && defaultLiquid);
                if (mode == LIQUID) glass.setRadius(top, top, bottom, bottom, false);
                else glass.setRadius(0);
            }
            lastTop = top;
            lastBottom = bottom;
            lastMode = mode;
        }
        boolean drawn = false;
        int save = canvas.save();
        try {
            canvas.clipPath(path);
            if (blur && glass != null && GlassEngine.getCurrentGlassSettings().isBlurEnabled
                    && Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated()) {
                int before = canvas.save();
                try {
                    glass.setBounds(l, t, r, b);
                    glass.draw(canvas);
                    drawn = glass.shouldHaveDisplayList();
                } catch (RuntimeException e) {
                    glass = null;
                    FileLog.e(e);
                } finally {
                    canvas.restoreToCount(before);
                }
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(tint(mode, surface, Theme.getColor(Theme.key_featuredStickers_addButton), opacity, drawn));
            canvas.drawPaint(paint);
            if (mode != CLASSIC) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(AndroidUtilities.dpf2(mode == LIQUID ? 1.6f : 1f));
                paint.setColor(ColorUtils.setAlphaComponent(Theme.isCurrentThemeDark() ? Color.WHITE : Color.BLACK,
                        mode == LIQUID ? 72 : 32));
                canvas.drawPath(path, paint);
            }
        } finally {
            canvas.restoreToCount(save);
        }
    }
}
