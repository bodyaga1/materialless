package app.exteraless.appearance;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;

import com.google.android.material.progressindicator.MateriallessCircularIndicator;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

/**
 * Эмуляция Material 3 CircularProgressIndicator: дуга-индикатор, дорожка (track) под ней
 * и зазор между ними; опционально — волнистая дуга (M3 Expressive).
 *
 * Обычно это делает com.google.android.material.progressindicator.CircularProgressIndicator;
 * здесь оно посчитано вручную теми же метриками: indicatorTrackGapSize = 2dp,
 * скруглённые торцы, волна 15/1.6/5 dp.
 */
public class M3CircularProgress {

    /** Стоковая отрисовка Telegram. */
    public static final int STYLE_LEGACY = 0;
    /** LoadingIndicator из M3 Expressive; рисует его сам com.google.android.material. */
    public static final int STYLE_LOADING_INDICATOR = 1;
    /** CircularProgressIndicator. */
    public static final int STYLE_CIRCULAR = 2;
    /** CircularProgressIndicator + волна. */
    public static final int STYLE_WAVY = 3;

    /**
     * Понижение стиля при выключённой настройке «MD3 Loaders»:
     * {@code if (!getNewLoadingStyle() && i != 0 && i != 1) i = 0;}
     */
    public static int degradeStyle(int style) {
        if (!AppearanceConfig.newLoadingStyle()
                && style != STYLE_LEGACY && style != STYLE_LOADING_INDICATOR) {
            return STYLE_LEGACY;
        }
        return style;
    }

    public static void prewarm() {
        if (!AppearanceConfig.newLoadingStyle()) {
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            try {
                Class.forName("com.google.android.material.loadingindicator.LoadingIndicatorDrawingDelegate");
            } catch (Throwable t) {
                FileLog.e(t);
            }
        });
    }

    /** Стиль, который считается здесь; стиль 1 рисует LoadingIndicator. */
    public static boolean isCircular(int style) {
        return style == STYLE_CIRCULAR || style == STYLE_WAVY;
    }

    private static final ThreadLocal<MateriallessCircularIndicator> transfer = new ThreadLocal<>();

    public static boolean animateTransfer() {
        return !AppearanceConfig.newLoadingStyle() || MaterialMotion.enabled();
    }

    public static boolean rotateTransfer() {
        return !AppearanceConfig.newLoadingStyle();
    }

    public static float transferSweep(float progress) {
        float sweep = 360f * progress;
        return AppearanceConfig.newLoadingStyle() ? sweep : Math.max(4f, sweep);
    }

    public static float transferInset(Paint paint, int legacyDp) {
        return AppearanceConfig.newLoadingStyle() ? paint.getStrokeWidth() / 2f : AndroidUtilities.dp(legacyDp);
    }

    public static void drawTransfer(Canvas canvas, RectF oval, float start, float sweep, Paint paint) {
        drawTransfer(canvas, oval, start, sweep, paint, true, .15f);
    }

    /** Preserve an existing surface's track opacity during its state transition. */
    public static void drawTransfer(Canvas canvas, RectF oval, float start, float sweep, Paint paint, float trackOpacity) {
        drawTransfer(canvas, oval, start, sweep, paint, true, trackOpacity);
    }

    /** No percentage is known: animate the native active segment without a determinate track. */
    public static void drawIndeterminateTransfer(Canvas canvas, RectF oval, float start, float sweep, Paint paint) {
        drawTransfer(canvas, oval, start, sweep, paint, false, 0f);
    }

    private static void drawTransfer(Canvas canvas, RectF oval, float start, float sweep, Paint paint,
                                     boolean determinate, float trackOpacity) {
        if (!AppearanceConfig.newLoadingStyle()) {
            canvas.drawArc(oval, start, sweep, false, paint);
            return;
        }
        if (oval.isEmpty() || (!determinate && sweep == 0f) || !Float.isFinite(sweep) || !Float.isFinite(start)
                || paint.getAlpha() == 0) return;
        final float radius = Math.min(oval.width(), oval.height()) / 2f;
        if (!Float.isFinite(radius) || radius <= 0f) return;
        sweep = Math.max(-360f, Math.min(360f, sweep));
        start = determinate && sweep >= 0f ? -90f : start;
        if (ApplicationLoader.applicationContext == null) {
            canvas.drawArc(oval, start, sweep, false, paint);
            return;
        }
        MateriallessCircularIndicator indicator = transfer.get();
        if (indicator == null) {
            indicator = new MateriallessCircularIndicator(ApplicationLoader.applicationContext);
            transfer.set(indicator);
        }
        final float density = AndroidUtilities.density;
        // Material circular track gap, adapted for very small transfer buttons.
        final float gap = (radius < 16f * density ? 2f : 4f) * density;
        final int trackColor = determinate && Math.abs(sweep) < 360f
                ? (paint.getColor() & 0x00ffffff) | (Math.round(paint.getAlpha() * Math.max(0f, Math.min(1f, trackOpacity))) << 24) : 0;
        indicator.drawArc(canvas, oval, start, sweep, paint, trackColor, gap);
    }

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private int trackColor;
    private float gap = AndroidUtilities.dp(2);
    private float waveAmplitude;
    private float waveLength;
    private float waveSpeed;
    private boolean waveEnabled = true;

    public M3CircularProgress() {
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setTrackColor(int color) {
        trackColor = color;
    }

    public int getTrackColor() {
        return trackColor;
    }

    /** indicatorTrackGapSize — dp(2). */
    public void setGap(float px) {
        gap = px;
    }

    /**
     * Волна. exteraGram для RadialProgressView: setWavyValues(dp(15), dp(1.6f), dp(5), 0.05f)
     * (RadialProgressView.java:288-296), для CircularProgressDrawable — wavelength dp(7),
     * amplitude dp(0.75f), speed dp(6) (CircularProgressDrawable.java:355-360).
     */
    public void setWavyValues(float wavelengthPx, float amplitudePx, float speedPx) {
        waveEnabled = true;
        waveLength = wavelengthPx;
        waveAmplitude = amplitudePx;
        waveSpeed = speedPx;
    }

    public void setWavy(boolean wavy) {
        waveEnabled = wavy;
    }

    public boolean isWavy() {
        return waveEnabled && waveAmplitude > 0 && waveLength > 0;
    }

    /**
     * @param oval        описанный прямоугольник дуги
     * @param startAngle  начало дуги в градусах
     * @param sweepAngle  длина дуги в градусах
     * @param paint       кисть индикатора (цвет/альфа/толщина берутся из неё)
     */
    public void draw(Canvas canvas, RectF oval, float startAngle, float sweepAngle, Paint paint) {
        final float radius = Math.min(oval.width(), oval.height()) / 2f;
        if (radius <= 0) {
            return;
        }
        float sweep = sweepAngle;
        if (sweep > 360) sweep = 360;
        if (sweep < -360) sweep = -360;

        if (trackColor != 0 && Math.abs(sweep) < 360) {
            final float gapDeg = (float) Math.toDegrees(gap / radius);
            final float rest = 360 - Math.abs(sweep) - gapDeg * 2;
            if (rest > 0) {
                trackPaint.setColor(trackColor);
                trackPaint.setAlpha((int) ((trackColor >>> 24) * (paint.getAlpha() / 255f)));
                trackPaint.setStrokeWidth(paint.getStrokeWidth());
                final float from = sweep >= 0 ? startAngle + sweep + gapDeg : startAngle + gapDeg;
                canvas.drawArc(oval, from, rest, false, trackPaint);
            }
        }

        if (isWavy()) {
            buildWavePath(oval, radius, startAngle, sweep);
            canvas.drawPath(path, paint);
        } else {
            canvas.drawArc(oval, startAngle, sweep, false, paint);
        }
    }

    private void buildWavePath(RectF oval, float radius, float startAngle, float sweepAngle) {
        path.reset();
        final float cx = oval.centerX();
        final float cy = oval.centerY();
        final int cycles = Math.max(3, Math.round((float) (2 * Math.PI * radius / waveLength)));
        final float turns = cycles * Math.abs(sweepAngle) / 360f;
        final int steps = Math.max(8, Math.min(180, (int) Math.ceil(turns * 12)));
        final double phase = waveSpeed <= 0 || !MaterialMotion.enabled()
                ? 0 : (SystemClock.elapsedRealtime() * .001 * waveSpeed / waveLength) % 1;
        final float amplitude = Math.min(radius * .22f, waveAmplitude);
        for (int i = 0; i <= steps; i++) {
            final float t = i / (float) steps;
            final float angle = startAngle + sweepAngle * t;
            final float offset = (float) (amplitude * Math.sin(2 * Math.PI * (turns * t + phase)));
            final double rad = Math.toRadians(angle);
            final float r = radius + offset;
            final float x = cx + (float) (r * Math.cos(rad));
            final float y = cy + (float) (r * Math.sin(rad));
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        if (Math.abs(sweepAngle) == 360f) path.close();
    }
}
