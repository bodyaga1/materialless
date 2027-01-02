package com.google.android.material.progressindicator;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.ContextThemeWrapper;

import com.google.android.material.R;

/**
 * Canvas adapter for the Material Components 1.14.0 circular drawing delegate.
 * Keeping this bridge in the delegate's package reuses Google's circular
 * indicator geometry and rounded caps without a second progress animator.
 * Review the package-private API when updating the pinned Material dependency.
 */
public final class MateriallessCircularIndicator {
    private final CircularProgressIndicatorSpec spec;
    private final CircularDrawingDelegate delegate;
    private final DrawingDelegate.ActiveIndicator active = new DrawingDelegate.ActiveIndicator();
    private final Rect bounds = new Rect();
    private final Paint piecePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix originalShader = new Matrix();
    private final Matrix localToCaller = new Matrix();
    private final Matrix callerToLocal = new Matrix();
    private final Matrix adjustedShader = new Matrix();
    private final float[] matrixValues = new float[9];

    public MateriallessCircularIndicator(Context context) {
        this(new CircularProgressIndicatorSpec(
                new ContextThemeWrapper(context, R.style.Theme_Material3_DayNight_NoActionBar), null, 0,
                R.style.Widget_Material3Expressive_CircularProgressIndicator));
    }

    MateriallessCircularIndicator(CircularProgressIndicatorSpec spec) {
        this.spec = spec;
        spec.indicatorInset = 0;
        spec.indicatorTrackGapSize = 0; // the caller reserves its active/track gap
        spec.waveAmplitude = 0;
        spec.waveSpeed = 0; // media owns the motion clock and true progress
        spec.wavelengthDeterminate = 0;
        spec.wavelengthIndeterminate = 0;
        spec.useRelativeTrackCornerRadius = true;
        spec.trackCornerRadiusFraction = .5f;
        delegate = new CircularDrawingDelegate(spec);
        active.isDeterminate = true;
    }

    /** Draws the official flat arc in the caller's centerline bounds, with Android signed angles. */
    public void drawArc(Canvas canvas, RectF oval, float startAngle, float sweepAngle,
                        Paint paint) {
        drawArc(canvas, oval, startAngle, sweepAngle, paint, 0, 0f);
    }

    /** Optionally draws the official gapped remaining track for determinate transfers. */
    public void drawArc(Canvas canvas, RectF oval, float startAngle, float sweepAngle,
                        Paint paint, int trackColor, float gapPx) {
        float diameter = Math.min(oval.width(), oval.height());
        float stroke = paint.getStrokeWidth();
        if (!Float.isFinite(diameter) || !Float.isFinite(stroke) || !Float.isFinite(startAngle)
                || !Float.isFinite(sweepAngle) || diameter <= 0f || stroke <= 0f
                || paint.getAlpha() == 0) return;

        float sweep = Math.max(-360f, Math.min(360f, sweepAngle));
        piecePaint.set(paint);
        piecePaint.setStyle(Paint.Style.STROKE);
        piecePaint.setStrokeCap(Paint.Cap.ROUND);
        piecePaint.setStrokeJoin(Paint.Join.ROUND);
        if (sweep == 0f) {
            if ((trackColor >>> 24) != 0) {
                piecePaint.setColor(trackColor);
                canvas.drawCircle(oval.centerX(), oval.centerY(), diameter / 2f, piecePaint);
            }
            return;
        }
        if (Math.abs(sweep) == 360f) {
            // A closed flat circle has no overlapping rounded ends.
            canvas.drawCircle(oval.centerX(), oval.centerY(), diameter / 2f, piecePaint);
            return;
        }

        // MDC uses integral physical-pixel sizes. Scale its local bounds once
        // to retain the host's actual floating-point diameter.
        float outer = diameter + stroke;
        int size = Math.max(2, Math.round(outer));
        float scale = outer / size;
        spec.trackThickness = Math.max(1, Math.min(size / 2, Math.round(stroke / scale)));
        spec.indicatorSize = size;
        boolean clockwise = sweep > 0f;
        spec.indicatorDirection = clockwise ? CircularProgressIndicator.INDICATOR_DIRECTION_CLOCKWISE
                : CircularProgressIndicator.INDICATOR_DIRECTION_COUNTERCLOCKWISE;
        active.startFraction = wrap((startAngle + 90f) / 360f * (clockwise ? 1f : -1f));
        active.endFraction = active.startFraction + Math.abs(sweep) / 360f;
        active.color = paint.getColor(); // includes the caller's alpha
        active.amplitudeFraction = 0f;
        active.phaseFraction = 0f;
        active.gapSize = 0;
        active.rotationDegree = 0f;
        bounds.set(0, 0, size, size);

        // Message-gradient shaders were defined in the caller's coordinates.
        // The delegate rotates/translates its own canvas; inverse-transform
        // the shader for this draw only and restore the original in finally.
        Shader shader = piecePaint.getShader();
        boolean hadShaderMatrix = false;
        boolean shaderAdjusted = false;
        if (shader != null) {
            originalShader.reset();
            hadShaderMatrix = shader.getLocalMatrix(originalShader);
            // local-to-caller = center translation * scale * -90° * optional Y reflection
            matrixValues[0] = 0f;
            matrixValues[1] = clockwise ? scale : -scale;
            matrixValues[2] = oval.centerX();
            matrixValues[3] = -scale;
            matrixValues[4] = 0f;
            matrixValues[5] = oval.centerY();
            matrixValues[6] = 0f;
            matrixValues[7] = 0f;
            matrixValues[8] = 1f;
            localToCaller.setValues(matrixValues);
            if (localToCaller.invert(callerToLocal)) {
                adjustedShader.setConcat(callerToLocal, originalShader);
                shader.setLocalMatrix(adjustedShader);
                shaderAdjusted = true;
            }
        }

        int save = canvas.save();
        try {
            canvas.translate(oval.centerX() - outer / 2f, oval.centerY() - outer / 2f);
            canvas.scale(scale, scale);
            delegate.validateSpecAndAdjustCanvas(canvas, bounds, 1f, false, false);
            if ((trackColor >>> 24) != 0 && Math.abs(sweep) < 360f) {
                // MDC determinate indicators ease the track gap in over the first 1%.
                float gapFraction = Math.min(1f, Math.abs(sweep) / 3.6f);
                int gap = Math.max(0, Math.round(Math.max(0f, gapPx) / scale * gapFraction));
                delegate.fillTrack(canvas, piecePaint, active.endFraction, active.startFraction + 1f,
                        trackColor, 255, gap);
            }
            delegate.fillIndicator(canvas, piecePaint, active, 255);
        } finally {
            canvas.restoreToCount(save);
            if (shaderAdjusted) shader.setLocalMatrix(hadShaderMatrix ? originalShader : null);
        }
    }

    private static float wrap(float value) {
        float fraction = value % 1f;
        return fraction < 0f ? fraction + 1f : fraction;
    }
}
