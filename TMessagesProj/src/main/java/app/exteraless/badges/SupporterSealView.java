package app.exteraless.badges;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.appearance.FloatingDockConfig;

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
    private final Bitmap bitmap;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final Matrix matrix = new Matrix();
    private final String number;
    private final int particleColor;
    private float yaw, pitch, downX, downY, lastX, lastY;
    private boolean dragging;
    private VelocityTracker velocity;
    private ValueAnimator motion;

    SupporterSealView(Context context, SupporterBadge badge, int particleColor) {
        super(context);
        bitmap = SupporterSealDrawable.artwork(context);
        number = badge == null ? null : badge.label();
        this.particleColor = particleColor;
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
        if (MaterialMotion.enabled() && yaw == 0 && pitch == 0) animateRotation(-24, 10, 0, 0, 420);
    }

    @Override protected void onDetachedFromWindow() {
        stopMotion();
        finishTouch();
        super.onDetachedFromWindow();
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
                        performClick();
                    }
                }
                finishTouch();
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                finishTouch();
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
        if (MaterialMotion.enabled()) animateRotation(yaw, pitch, 0, 0, 280);
        else { yaw = pitch = 0; invalidate(); }
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float extent = Math.min(getWidth(), getHeight());
        if (bitmap == null || extent <= 0) return;
        canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() / 2f);
        drawParticles(canvas, extent);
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
        canvas.drawBitmap(bitmap, matrix, paint);
        if (!front && number != null) {
            canvas.save();
            canvas.concat(matrix);
            float w = bitmap.getWidth(), h = bitmap.getHeight();
            paint.setColor(0xff3d2418);
            RectF plaque = new RectF(w * .29f, h * .72f, w * .71f, h * .82f);
            canvas.drawRoundRect(plaque, h * .05f, h * .05f, paint);
            paint.setColor(0xffffe2b9);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(Math.min(h * .051f, w * .37f / Math.max(1, number.length()) * 1.5f));
            canvas.drawText(number, w * .5f, plaque.centerY() - (paint.ascent() + paint.descent()) / 2f, paint);
            canvas.restore();
        }
    }

    private void drawParticles(Canvas canvas, float extent) {
        for (int i = 0; i < 26; i++) {
            double theta = i * 2.39996323;
            float radius = extent * (.29f + (i % 5) * .039f);
            float x = (float) Math.cos(theta) * radius, y = (float) Math.sin(theta) * radius;
            float s = dp(i % 5 == 0 ? 4 : 2);
            paint.setColor(particleColor);
            paint.setAlpha(45 + i % 4 * 19);
            path.rewind();
            path.moveTo(x, y - s); path.lineTo(x + s * .23f, y - s * .23f);
            path.lineTo(x + s, y); path.lineTo(x + s * .23f, y + s * .23f);
            path.lineTo(x, y + s); path.lineTo(x - s * .23f, y + s * .23f);
            path.lineTo(x - s, y); path.lineTo(x - s * .23f, y - s * .23f); path.close();
            canvas.drawPath(path, paint);
        }
        paint.setAlpha(255);
    }

    private static int mixShade(int base, float light) {
        float f = .55f + light * .6f;
        return Color.rgb(Math.min(255, Math.round(Color.red(base) * f)),
                Math.min(255, Math.round(Color.green(base) * f)), Math.min(255, Math.round(Color.blue(base) * f)));
    }
}
