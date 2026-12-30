package org.telegram.ui.Stories;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.rectTmp;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.Log;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;

import app.exteraless.appearance.MaterialMotion;

public class StoryLinesDrawable {

    /** The material duration and volume overlay span the story card; classic keeps its inset. */
    static int horizontalInset(boolean material) {
        return dp(material ? 0 : 5);
    }

    private final View view;
    private final PeerStoriesView.SharedResources sharedResources;

    private final AnimatedFloat zoomT;

    private final TextPaint zoomHintPaint;
    private final StaticLayout zoomHintLayout;
    private final float zoomHintLayoutLeft, zoomHintLayoutWidth;

    public StoryLinesDrawable(View view, PeerStoriesView.SharedResources sharedResources) {
        this.view = view;
        this.sharedResources = sharedResources;
        zoomT = new AnimatedFloat(view, 0, 360, CubicBezierInterpolator.EASE_OUT_QUINT);

        zoomHintPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        zoomHintPaint.setTextSize(dp(14));
        zoomHintPaint.setColor(0xffffffff);
        zoomHintPaint.setShadowLayer(dp(3), 0, dp(1), 0x30000000);
        zoomHintLayout = new StaticLayout(LocaleController.getString(R.string.StorySeekHelp), zoomHintPaint, AndroidUtilities.displaySize.x, Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
        zoomHintLayoutLeft = zoomHintLayout.getLineCount() > 0 ? zoomHintLayout.getLineLeft(0) : 0;
        zoomHintLayoutWidth = zoomHintLayout.getLineCount() > 0 ? zoomHintLayout.getLineWidth(0) : 0;
    }

    float bufferingProgress;
    boolean incrementBuffering;
    int lastPosition;

    private final Paint materialPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wavePath = new Path();
    private final RectF materialRect = new RectF();
    private float waveAmount;
    private float wavePhase;
    private long waveFrameTime;
    private static final float TAU = (float) (Math.PI * 2);

    /** Keep every segment visible, even if a fixed gap would exceed the available width. */
    private static float materialGap(float available, int count, float desired) {
        return count > 1 ? Math.min(desired, available * .30f / (count - 1)) : 0f;
    }

    private static float materialSplitGap(float width, float progress, float desired) {
        return Math.min(desired, width * Math.min(progress, 1f - progress) * .75f);
    }

    private void resetWave() {
        waveAmount = 0f;
        wavePhase = 0f;
        waveFrameTime = 0;
    }

    // The phase stops immediately on pause; only the amplitude eases to a straight line.
    private boolean updateWave(long now, boolean animate, boolean playing) {
        if (!animate) {
            resetWave();
            return false;
        }
        float delta = waveFrameTime == 0 ? 0f : Math.min(48f, Math.max(0, now - waveFrameTime));
        waveFrameTime = now;
        waveAmount = Math.max(0f, Math.min(1f, waveAmount + (playing ? delta : -delta) / 180f));
        if (playing) {
            wavePhase = (wavePhase + delta * TAU / 950f) % TAU;
        } else if (waveAmount == 0f) {
            waveFrameTime = 0;
        }
        return playing || waveAmount > 0f;
    }

    private void drawMaterialRect(Canvas canvas, float left, float right, float center, float height, Paint paint) {
        if (right <= left || height <= 0f) return;
        materialRect.set(left, center - height / 2f, right, center + height / 2f);
        float radius = Math.min(height, right - left) / 2f;
        canvas.drawRoundRect(materialRect, radius, radius, paint);
    }

    private void drawMaterialFill(Canvas canvas, float left, float right, float center, float height) {
        if (right <= left) return;
        float innerWidth = right - left - height;
        if (waveAmount <= 0f || innerWidth < dpf2(6)) {
            drawMaterialRect(canvas, left, right, center, height, materialPaint);
            return;
        }
        // Round stroke caps stay inside this segment; taper the wave at both ends.
        float x = left + height / 2f;
        float amplitude = dpf2(.9f) * waveAmount * waveAmount * (3f - 2f * waveAmount);
        wavePaint.setColor(materialPaint.getColor());
        wavePaint.setAlpha(materialPaint.getAlpha());
        wavePaint.setStyle(Paint.Style.STROKE);
        wavePaint.setStrokeWidth(height);
        wavePaint.setStrokeCap(Paint.Cap.ROUND);
        wavePaint.setStrokeJoin(Paint.Join.ROUND);
        wavePath.rewind();
        wavePath.moveTo(x, center);
        float step = Math.max(1f, dpf2(.8f));
        float wavelength = dpf2(16);
        float taper = dpf2(6);
        for (float dx = step; dx < innerWidth; dx += step) {
            float envelope = Math.min(1f, Math.min(dx, innerWidth - dx) / taper);
            wavePath.lineTo(x + dx, center + amplitude * envelope * (float) Math.sin(wavePhase + dx * TAU / wavelength));
        }
        wavePath.lineTo(x + innerWidth, center);
        canvas.drawPath(wavePath, wavePaint);
    }

    private void drawMaterial(Canvas canvas, int fullWidth, int side, int index, float progress,
                              int count, float opacity, float zoom, boolean playing, boolean visible,
                              View redrawHost, int accent, int muted) {
        float available = Math.max(0f, fullWidth - side * 2f);
        if (available <= 0f || opacity <= 0f) {
            resetWave();
            return;
        }
        progress = Float.isNaN(progress) ? 0f : Math.max(0f, Math.min(1f, progress));
        float gap = materialGap(available, count, dpf2(4));
        float width = (available - gap * (count - 1)) / count;
        float currentWidth = AndroidUtilities.lerp(width, available, zoom);
        float currentHeight = AndroidUtilities.lerp(dpf2(4.5f), dpf2(5), zoom);
        float splitGap = materialSplitGap(currentWidth, progress, dpf2(2));
        boolean canWave = currentWidth * progress - splitGap / 2f >= currentHeight + dpf2(6);
        boolean animate = visible && redrawHost.isAttachedToWindow() && redrawHost.isShown()
                && canWave && MaterialMotion.enabled();
        if (updateWave(SystemClock.uptimeMillis(), animate, playing && zoom == 0f && progress < 1f)) {
            redrawHost.postInvalidateOnAnimation();
        }

        final int save = canvas.save();
        if (LocaleController.isRTL) {
            canvas.translate(fullWidth, 0);
            canvas.scale(-1f, 1f);
        }
        float center = dpf2(3.5f);
        int drawAlpha = Math.round(255f * Math.min(1f, opacity));
        for (int a = 0; a < count; a++) {
            float left = side + (gap + width) * a;
            float right = left + width;
            if (zoom > 0f) {
                left = Utilities.clamp(AndroidUtilities.lerp(left, (a - index) * (float) fullWidth + side, zoom), fullWidth - side, side);
                right = Utilities.clamp(AndroidUtilities.lerp(right, (a - index + 1) * (float) fullWidth - side, zoom), fullWidth - side, side);
            }
            if (right <= left) continue;
            materialPaint.setColor(a <= index ? accent : muted);
            materialPaint.setAlpha(drawAlpha);
            if (a != index) {
                drawMaterialRect(canvas, left, right, center, dpf2(3.5f), materialPaint);
                continue;
            }
            float end = AndroidUtilities.lerp(left, right, progress);
            float separation = materialSplitGap(right - left, progress, dpf2(2));
            materialPaint.setColor(muted);
            materialPaint.setAlpha(drawAlpha);
            drawMaterialRect(canvas, end + separation / 2f, right, center, currentHeight, materialPaint);
            materialPaint.setColor(accent);
            materialPaint.setAlpha(drawAlpha);
            drawMaterialFill(canvas, left, end - separation / 2f, center, currentHeight);
        }
        canvas.restoreToCount(save);
    }

    public void draw(
        Canvas canvas,
        int fullWidth,
        int index,
        float progress,
        int count,
        float hideInterfaceAlpha,
        float alpha,
        boolean buffering,
        boolean zoom,
        float zoomProgress,
        boolean playing,
        boolean visible,
        View redrawHost,
        int accent,
        int muted
    ) {
        if (count <= 0) {
            resetWave();
            return;
        }

        buffering = buffering && !zoom;
        if (lastPosition != index) {
            resetWave();
            bufferingProgress = 0;
            incrementBuffering = true;
        }
        lastPosition = index;

        Paint barPaint = sharedResources.barPaint;
        Paint selectedBarPaint = sharedResources.selectedBarPaint;

        //final int minStoryWidth = AndroidUtilities.dp(4);
        final boolean material = view instanceof PeerStoriesView && ((PeerStoriesView) view).useMaterialStoryLayout();
        final int side = horizontalInset(material);
        final float barHeight = dpf2(material ? 4 : 2);
        int gapWidth;
        if (count > 100) {
            gapWidth = 1;
        } else if (count >= 50) {
            gapWidth = dp(1);
        } else {
            gapWidth = dp(material && count < 20 ? 4 : 2);
        }
        final float sectionWidth = Math.max(0, fullWidth - side * 2 - gapWidth * (count - 1)) / (float) count;
       // final int scrollWidth = sectionWidth * count + dp(2) * (count - 1);
        final float indexX = side + gapWidth * index + sectionWidth * (index + .5f);
        final float scrollX = 0;//scrollT.set(Utilities.clamp(indexX - fullWidth / 2f, scrollWidth - (fullWidth - dp(10)), 0));

        float roundRadius = Math.min(sectionWidth / 2f, barHeight / 2f);

        // zoom
        float zoomT = this.zoomT.set(zoom);
        if (zoomT > 0) {
            progress = AndroidUtilities.lerp(progress, zoomProgress, zoomT);

            canvas.save();
            zoomHintPaint.setAlpha((int) (0xFF * zoomT));
            zoomHintPaint.setShadowLayer(dp(3), 0, dp(1), Theme.multAlpha(0x30000000, zoomT));
            canvas.translate((fullWidth - zoomHintLayoutWidth) / 2f - zoomHintLayoutLeft, AndroidUtilities.lerp(dp(4), dp(16), zoomT));
            zoomHintLayout.draw(canvas);
            canvas.restore();
        }

        if (material) {
            drawMaterial(canvas, fullWidth, side, index, progress, count, alpha * hideInterfaceAlpha,
                    zoomT, playing, visible, redrawHost, accent, muted);
            return;
        }
        resetWave();

        for (int a = 0; a < count; a++) {
            float aalpha = alpha;
            float x = -scrollX + side + gapWidth * a + sectionWidth * a;
            if (zoomT > 0 && index != a) {
//                aalpha *= (1f - zoomT);
            }
            if (x > fullWidth || x + sectionWidth < 0 || aalpha <= 0) {
                continue;
            }
            float rr = AndroidUtilities.lerp(roundRadius, dpf2(2), zoomT);
            float currentProgress;
            int baseAlpha = 0x55;
            if (a <= index) {
                if (a == index) {
                    currentProgress = progress;
                    rectTmp.set(x, 0, x + sectionWidth, AndroidUtilities.lerp(barHeight, dpf2(5), zoomT * (index == a ? 1 : 0)));
                    int bufferingAlpha = 0;
                    if (buffering) {
                        if (incrementBuffering) {
                            bufferingProgress += 16 / 600f;
                            if (bufferingProgress > 0.5f) {
                                incrementBuffering = false;
                            }
                        } else {
                            bufferingProgress -= 16 / 600f;
                            if (bufferingProgress < -0.5f) {
                                incrementBuffering = true;
                            }
                        }
                        bufferingAlpha = (int) ((0x33) * aalpha * hideInterfaceAlpha * bufferingProgress);
                    }
                    barPaint.setAlpha((int) ((0x55) * aalpha * hideInterfaceAlpha) + bufferingAlpha);
                    if (zoomT > 0) {
                        rectTmp.left =  Utilities.clamp(AndroidUtilities.lerp(rectTmp.left, (a - index) * fullWidth + side, zoomT), fullWidth - side, side);
                        rectTmp.right = Utilities.clamp(AndroidUtilities.lerp(rectTmp.right, (a - index + 1) * fullWidth - side, zoomT), fullWidth - side, side);
                    }
                    canvas.drawRoundRect(rectTmp, rr, rr, barPaint);
                    // baseAlpha = 0x50;
                } else {
                    currentProgress = 1.0f;
                }
            } else {
                currentProgress = 1.0f;
            }
            rectTmp.set(x, 0, x + sectionWidth, AndroidUtilities.lerp(barHeight, dpf2(5), zoomT * (index == a ? 1 : 0)));
            if (zoomT > 0) {
                rectTmp.left =  Utilities.clamp(AndroidUtilities.lerp(rectTmp.left, (a - index) * fullWidth + side, zoomT), fullWidth - side, side);
                rectTmp.right = Utilities.clamp(AndroidUtilities.lerp(rectTmp.right, (a - index + 1) * fullWidth - side, zoomT), fullWidth - side, side);
            }
            rectTmp.right = AndroidUtilities.lerp(rectTmp.left, rectTmp.right, currentProgress);

            Paint paint;
            if (a <= index) {
                selectedBarPaint.setAlpha((int) (0xFF * aalpha * hideInterfaceAlpha));
                paint = selectedBarPaint;
            } else {
                barPaint.setAlpha((int) (baseAlpha * aalpha * hideInterfaceAlpha));
                paint = barPaint;
            }
            canvas.drawRoundRect(rectTmp, rr, rr, paint);
        }
    }
}
