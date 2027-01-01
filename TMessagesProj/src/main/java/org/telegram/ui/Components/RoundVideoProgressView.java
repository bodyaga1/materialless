package org.telegram.ui.Components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

import app.exteraless.features.BuiltInFeatures;
import app.exteraless.player.RoundVideoPlaybackProgress;

/** Draws the round-video recording progress on its original bounds. */
public final class RoundVideoProgressView extends FrameLayout {
    private final Paint backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG) {
        @Override
        public void setAlpha(int alpha) {
            super.setAlpha(alpha);
            backgroundPaint.setAlpha(Math.round(alpha * 0.20f));
            invalidate();
        }
    };
    private final RectF arcBounds = new RectF();
    private final float strokeWidth;
    private final float ringInset;

    private float progress;
    private boolean recording;
    private boolean recorderPanel;
    private boolean iosStyle;
    private app.exteraless.camera.ZentibaRoundVisual zentibaVisual;
    public void setZentibaVisual(app.exteraless.camera.ZentibaRoundVisual v) {zentibaVisual = v; invalidate();}
    private final Paint iosProgressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Theme.ResourcesProvider resourcesProvider;
    private RoundVideoPlaybackProgress expressiveRing;

    /** Creates a round-video progress view matching the legacy camera ring. */
    public RoundVideoProgressView(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        strokeWidth = AndroidUtilities.dp(3);
        ringInset = AndroidUtilities.dp(5) + strokeWidth * 0.5f;
        configureStroke(backgroundPaint, 0.20f);
        configureStroke(progressPaint, 1f);
        configureStroke(iosProgressPaint, .6f);
        iosProgressPaint.setStrokeWidth(AndroidUtilities.dp(4));
        setWillNotDraw(false);
    }

    /** Returns the paint controlling the whole ring opacity. */
    public Paint getPaint() {
        return progressPaint;
    }

    /** Sets normalized recorded progress. */
    public void setProgress(float progress) {
        float value = clamp(progress, 0f, 1f);
        if (this.progress == value) return;
        this.progress = value;
        invalidate();
    }

    public void setRecording(boolean recording) {
        if (this.recording == recording) return;
        this.recording = recording;
        if (!recording && expressiveRing != null) expressiveRing.resetMotion();
        invalidate();
    }

    public void setRecorderPanel(boolean active) {
        if (recorderPanel == active) return;
        recorderPanel = active;
        invalidate();
    }

    public void setIosStyle(boolean iosStyle) {
        this.iosStyle = iosStyle;
        if (expressiveRing != null) expressiveRing.resetMotion();
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (expressiveRing != null) expressiveRing.resetMotion();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        arcBounds.set(
                ringInset,
                ringInset,
                getWidth() - ringInset,
                getHeight() - ringInset
        );
        if (iosStyle) {
            // Reference RecordingProgressView.swift: no background track, 4pt round-capped
            // white arc, starting at 12 o'clock. Drive it with the real recorded duration.
            float inset = AndroidUtilities.dp(4);
            arcBounds.set(inset, inset, getWidth() - inset, getHeight() - inset);
            iosProgressPaint.setAlpha(Math.round(progressPaint.getAlpha() * .6f));
            if (zentibaVisual == null) canvas.drawArc(arcBounds, -90f, progress * 360f, false, iosProgressPaint);
        } else if (app.exteraless.camera.LocalRoundVideoShape.selected() != 0) {
            if (expressiveRing == null) expressiveRing = new RoundVideoPlaybackProgress();
            expressiveRing.drawShapedRecording(canvas, arcBounds, progress, progressPaint.getAlpha() / 255f,
                    Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider));
        } else if (BuiltInFeatures.expressiveSettings() || recorderPanel) {
            if (expressiveRing == null) expressiveRing = new RoundVideoPlaybackProgress();
            expressiveRing.drawRecording(canvas, arcBounds, progress, progressPaint.getAlpha() / 255f,
                    Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider), this, recording);
        } else {
            if (expressiveRing != null) expressiveRing.resetMotion();
            canvas.drawOval(arcBounds, backgroundPaint);
            canvas.drawArc(arcBounds, -90f, progress * 360f, false, progressPaint);
        }
    }

    private static void configureStroke(Paint paint, float alpha) {
        paint.setColor(Color.WHITE);
        paint.setAlpha(Math.round(255f * alpha));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(AndroidUtilities.dp(3));
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
