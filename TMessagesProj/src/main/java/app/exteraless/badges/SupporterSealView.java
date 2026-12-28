package app.exteraless.badges;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import java.util.concurrent.ThreadLocalRandom;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.appearance.FloatingDockConfig;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.Premium.StarParticlesView;

import static org.telegram.messenger.AndroidUtilities.dp;

/** A real extruded, beveled mesh with two textured faces and perspective projection.
 * Canvas renders the mesh without a separate GL context or third-party dependency. */
final class SupporterSealView extends View {
    private static final int N = SupporterSealGeometry.COUNT;
    private static final int RINGS = 4;
    private static final float[] Z = {SupporterSealGeometry.HALF_DEPTH, .065f, -.065f, -SupporterSealGeometry.HALF_DEPTH};
    private static final float[] RADIUS = {1f, 1.018f, 1.018f, 1f};
    private final SupporterSealGeometry geometry = new SupporterSealGeometry();
    private final float[][] rings = new float[RINGS][N * 3];
    private final float[] corners = new float[12], destination = new float[8], source = new float[8];
    private final int[] sideOrder = new int[N * (RINGS - 1)];
    private final float[] depth = new float[sideOrder.length];
    private final int[] shade = new int[sideOrder.length];
    private final Bitmap bitmap, backside;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final Matrix matrix = new Matrix();
    private final String number;
    private final StarParticlesView.Drawable particles;
    private static final long RETURN_DELAY_MS = 1400;
    private boolean returnPending, idlePending, opening = true;
    private final Rect visibleRect = new Rect();
    private final Runnable idleTurn = this::startIdleTurn;
    private final Runnable returnToFront = () -> {
        returnPending = false;
        if (!isAttachedToWindow() || this.velocity != null) return;
        returnHome();
    };
    private float yaw, pitch, downX, downY, lastX, lastY;
    private boolean dragging;
    private VelocityTracker velocity;
    private ValueAnimator motion;

    SupporterSealView(Context context, SupporterBadge badge, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        bitmap = SupporterSealDrawable.artwork(context);
        backside = SupporterSealDrawable.backside(context);
        number = badge == null ? null : badge.label();
        // Reuse the same Telegram star renderer configured by exteraGram's
        // SupporterArrowView, without importing its branded arrow or GL model.
        int count = switch (SharedConfig.getDevicePerformanceClass()) {
            case SharedConfig.PERFORMANCE_CLASS_HIGH -> 90;
            case SharedConfig.PERFORMANCE_CLASS_AVERAGE -> 50;
            default -> 25;
        };
        particles = new StarParticlesView.Drawable(count);
        particles.type = 100;
        particles.roundEffect = true;
        particles.useGradient = false;
        particles.useBlur = false;
        particles.forceMaxAlpha = true;
        particles.checkBounds = true;
        particles.size1 = 4;
        particles.k1 = particles.k2 = particles.k3 = .98f;
        particles.colorKey = Theme.key_featuredStickers_addButton;
        particles.resourcesProvider = resourcesProvider;
        particles.init();
        if (bitmap != null) {
            source[2] = source[4] = bitmap.getWidth();
            source[5] = source[7] = bitmap.getHeight();
        }
        setClickable(true);
        setFocusable(true);
        setContentDescription(FloatingDockConfig.tr("Объёмная печать materialless. Проведи пальцем, чтобы вращать.",
                "Three-dimensional materialless seal. Drag to rotate."));
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        opening = true;
        yaw = pitch = 0;
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(returnToFront);
        returnPending = false;
        cancelIdleTurn();
        stopMotion();
        finishTouch();
        super.onDetachedFromWindow();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float extent = Math.min(w, h);
        particles.rect.set(w / 2f - extent * .40f, h / 2f - extent * .37f,
                w / 2f + extent * .40f, h / 2f + extent * .37f);
        particles.rect2.set(0, 0, w, h);
        particles.resetPositions();
    }

    private void scheduleReturn() {
        removeCallbacks(returnToFront);
        returnPending = true;
        postDelayed(returnToFront, RETURN_DELAY_MS);
    }

    private boolean canAutoRotate() {
        return isAttachedToWindow() && isShown() && getWindowVisibility() == VISIBLE
                && MaterialMotion.enabled() && getLocalVisibleRect(visibleRect) && velocity == null;
    }

    private void cancelIdleTurn() {
        removeCallbacks(idleTurn);
        idlePending = false;
    }

    private void maybeScheduleIdleTurn() {
        if (idlePending || returnPending || velocity != null || motion != null && motion.isRunning()
                || !canAutoRotate()) return;
        idlePending = true;
        postDelayed(idleTurn, opening ? 240 : ThreadLocalRandom.current().nextLong(2500, 5201));
    }

    private void startIdleTurn() {
        idlePending = false;
        if (returnPending || !canAutoRotate() || motion != null && motion.isRunning()) return;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        boolean intro = opening;
        opening = false;
        float direction = random.nextBoolean() ? 1f : -1f;
        boolean reverse = !intro && random.nextBoolean();
        float tilt = random.nextFloat() * 22f - 11f;
        // A slow front-to-back turn, a moment to see the engraving, and a
        // return to the front. Alternate full revolutions and reverse turns.
        stopMotion();
        motion = ValueAnimator.ofFloat(0f, 1f);
        motion.setDuration(intro ? 2100 : random.nextLong(2400, 3401));
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(a -> {
            if (!canAutoRotate()) {
                stopMotion();
                yaw = pitch = 0;
                invalidate();
                return;
            }
            float t = (float) a.getAnimatedValue();
            float progress = SupporterSealGeometry.showcaseProgress(t);
            yaw = SupporterSealGeometry.wrap(direction * 360f *
                    (reverse && progress > .5f ? 1f - progress : progress));
            pitch = t == 1f ? 0f : tilt * (float) Math.sin(Math.PI * progress);
            invalidate();
        });
        motion.start();
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (!visible) {
            removeCallbacks(returnToFront);
            returnPending = false;
            cancelIdleTurn();
            stopMotion();
            finishTouch();
            yaw = pitch = 0;
        } else {
            invalidate();
        }
    }

    private void returnHome() {
        if (MaterialMotion.enabled() && isAttachedToWindow() && isShown()
                && getWindowVisibility() == VISIBLE && getLocalVisibleRect(visibleRect)) {
            animateRotation(yaw, pitch, SupporterSealGeometry.nearestRest(yaw),
                    SupporterSealGeometry.nearestRest(pitch), 580);
        } else {
            stopMotion();
            yaw = pitch = 0;
            invalidate();
        }
    }

    private void stopMotion() {
        if (motion != null) {
            motion.cancel();
            motion = null;
        }
    }

    private void animateRotation(float fromYaw, float fromPitch, float toYaw, float toPitch, long millis) {
        stopMotion();
        motion = ValueAnimator.ofFloat(0, 1);
        motion.setDuration(millis);
        motion.setInterpolator(new DecelerateInterpolator(1.7f));
        motion.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            yaw = SupporterSealGeometry.wrap(fromYaw + (toYaw - fromYaw) * t);
            pitch = SupporterSealGeometry.wrap(fromPitch + (toPitch - fromPitch) * t);
            invalidate();
        });
        motion.start();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                removeCallbacks(returnToFront);
                returnPending = false;
                cancelIdleTurn();
                opening = false;
                stopMotion();
                finishTouch();
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                velocity = VelocityTracker.obtain();
                velocity.addMovement(event);
                downX = lastX = event.getX();
                downY = lastY = event.getY();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (velocity == null) return false;
                if (event.getPointerCount() != 1) {
                    finishTouch();
                    scheduleReturn();
                    return true;
                }
                velocity.addMovement(event);
                float x = event.getX(), y = event.getY();
                if (!dragging && Math.hypot(x - downX, y - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    dragging = true;
                }
                if (dragging) {
                    yaw = SupporterSealGeometry.wrap(yaw + (x - lastX) * 280f / Math.max(1, getWidth()));
                    pitch = SupporterSealGeometry.wrap(pitch - (y - lastY) * 280f / Math.max(1, getHeight()));
                    invalidate();
                }
                lastX = x;
                lastY = y;
                return true;
            case MotionEvent.ACTION_UP:
                if (velocity != null) {
                    velocity.addMovement(event);
                    velocity.computeCurrentVelocity(1000, dp(2400));
                    if (dragging && MaterialMotion.enabled()) {
                        float dyaw = velocity.getXVelocity() * 65f / Math.max(1, getWidth());
                        float dpitch = -velocity.getYVelocity() * 65f / Math.max(1, getHeight());
                        if (Math.abs(dyaw) + Math.abs(dpitch) > 4f) {
                            animateRotation(yaw, pitch, yaw + dyaw, pitch + dpitch, 450);
                        }
                    } else if (!dragging) {
                        finishTouch();
                        performClick();
                        return true;
                    }
                }
                finishTouch();
                scheduleReturn();
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                finishTouch();
                scheduleReturn();
                return true;
            default:
                return true;
        }
    }

    private void finishTouch() {
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
        dragging = false;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
    }

    @Override public boolean performClick() {
        super.performClick();
        removeCallbacks(returnToFront);
        returnPending = false;
        cancelIdleTurn();
        opening = false;
        returnHome();
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float extent = Math.min(getWidth(), getHeight());
        if (bitmap == null || extent <= 0) return;
        maybeScheduleIdleTurn();
        drawParticles(canvas);
        canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() / 2f);
        canvas.scale(extent * .37f, extent * .37f);
        geometry.rotate(yaw, pitch);
        for (int ring = 0; ring < RINGS; ring++) {
            for (int i = 0; i < N; i++) {
                geometry.project(SupporterSealGeometry.OUTLINE[i * 2] * RADIUS[ring],
                        SupporterSealGeometry.OUTLINE[i * 2 + 1] * RADIUS[ring], Z[ring], rings[ring], 3 * i);
            }
        }
        // Cull back-facing quads, then paint the visible bevels and rim far to near.
        int visible = 0;
        for (int ring = 0; ring < RINGS - 1; ring++) {
            float[] a = rings[ring], b = rings[ring + 1];
            for (int i = 0; i < N; i++) {
                int p = i * 3, q = ((i + 1) % N) * 3;
                float cross = (b[p] - a[p]) * (a[q + 1] - a[p + 1])
                        - (b[p + 1] - a[p + 1]) * (a[q] - a[p]);
                if (cross <= 0) continue;
                int id = ring * N + i;
                depth[id] = (a[p + 2] + a[q + 2] + b[p + 2] + b[q + 2]) * .25f;
                float normalLight = .5f - .5f * SupporterSealGeometry.OUTLINE[2 * i + 1];
                float light = Math.max(.18f, Math.min(1f, normalLight * .7f + depth[id] * .18f + .2f));
                int base = ring == 1 ? 0xff794724 : 0xffb77d4b;
                shade[id] = mixShade(base, light);
                int at = visible++;
                while (at > 0 && depth[sideOrder[at - 1]] > depth[id]) {
                    sideOrder[at] = sideOrder[at - 1]; at--;
                }
                sideOrder[at] = id;
            }
        }
        for (int j = 0; j < visible; j++) {
            int id = sideOrder[j], ring = id / N, i = id % N;
            int p = i * 3, q = ((i + 1) % N) * 3;
            float[] a = rings[ring], b = rings[ring + 1];
            path.rewind();
            path.moveTo(a[p], a[p + 1]); path.lineTo(b[p], b[p + 1]);
            path.lineTo(b[q], b[q + 1]); path.lineTo(a[q], a[q + 1]); path.close();
            paint.setColor(shade[id]);
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
            paint.setStrokeWidth(.003f); // seal subpixel gaps between adjoining faces
            canvas.drawPath(path, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        float facing = geometry.frontFacing();
        if (Math.abs(facing) > .003f) drawFace(canvas, facing > 0);
        canvas.restore();
    }

    private void drawFace(Canvas canvas, boolean front) {
        float z = front ? Z[0] : Z[3], direction = front ? 1f : -1f;
        geometry.project(-direction, -1, z, corners, 0);
        geometry.project(direction, -1, z, corners, 3);
        geometry.project(direction, 1, z, corners, 6);
        geometry.project(-direction, 1, z, corners, 9);
        for (int i = 0; i < 4; i++) {
            destination[i * 2] = corners[i * 3];
            destination[i * 2 + 1] = corners[i * 3 + 1];
        }
        if (!matrix.setPolyToPoly(source, 0, destination, 0, 4)) return;
        paint.setColor(Color.WHITE);
        Bitmap face = front ? bitmap : backside;
        if (face == null) return;
        canvas.drawBitmap(face, matrix, paint);
        if (!front && number != null) {
            canvas.save();
            canvas.concat(matrix);
            float w = bitmap.getWidth(), h = bitmap.getHeight();
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(h * .115f);
            float maxWidth = w * .41f;
            float measured = paint.measureText(number);
            if (measured > maxWidth) paint.setTextSize(paint.getTextSize() * maxWidth / measured);
            float centerY = h * .5f - (paint.ascent() + paint.descent()) / 2f;
            // A central recessed number replaces the Telegram arrow and the old plaque.
            paint.setColor(0xff160d09);
            canvas.drawText(number, w * .5f, centerY + h * .004f, paint);
            paint.setColor(0xffc49a67);
            canvas.drawText(number, w * .5f, centerY, paint);
            canvas.restore();
        }
    }

    private void drawParticles(Canvas canvas) {
        if (!isAttachedToWindow() || !isShown() || getWindowVisibility() != VISIBLE
                || !MaterialMotion.enabled() || !LiteMode.isEnabled(LiteMode.FLAG_PARTICLES)) return;
        // Moving the seal slows the radial particles; settle smoothly to the
        // normal idle speed when the finger and the inertial animation stop.
        float targetSpeed = velocity != null || motion != null && motion.isRunning() ? .20f : 1f;
        particles.speedScale += (targetSpeed - particles.speedScale) * .14f;
        particles.onDraw(canvas);
        postInvalidateOnAnimation();
    }

    private static int mixShade(int base, float light) {
        float f = .55f + light * .6f;
        return Color.rgb(Math.min(255, Math.round(Color.red(base) * f)),
                Math.min(255, Math.round(Color.green(base) * f)), Math.min(255, Math.round(Color.blue(base) * f)));
    }
}
