package app.exteraless.badges;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LightingColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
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
    private final int N;
    private final float[] outline;
    private final SupporterBadge.Kind kind;
    private static final int RINGS = 4;
    private static final float[] Z = {SupporterSealGeometry.HALF_DEPTH, .065f, -.065f, -SupporterSealGeometry.HALF_DEPTH};
    private static final float[] RADIUS = {1f, 1.018f, 1.018f, 1f};
    private final SupporterSealGeometry geometry = new SupporterSealGeometry();
    private final float[][] rings;
    private final float[] corners = new float[12], destination = new float[8], source = new float[8];
    private final int[] sideOrder;
    private final float[] depth;
    private final int[] shade;
    private final Bitmap bitmap, backside;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final Path engraving = new Path(), engravingShadow = new Path(), engravingHighlight = new Path();
    private final Matrix matrix = new Matrix();
    private final Path orbitFar = new Path(), orbitNear = new Path();
    private final float[] orbitPoints = new float[73 * 3];
    private final Paint ambientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LightingColorFilter[] faceLighting = new LightingColorFilter[33];
    private final LinearGradient farRingLight = new LinearGradient(-1, -1, 1, 1,
            new int[]{0xffd9d3f0, 0xffb6a9dc, 0xff766a99}, null, Shader.TileMode.CLAMP);
    private final LinearGradient nearRingLight = new LinearGradient(-1, -1, 1, 1,
            new int[]{0xfffaf7ff, 0xffdbd4f5, 0xff9f90ca}, null, Shader.TileMode.CLAMP);
    private final float[] snowOrigin = new float[3];
    private final int snowCount;
    private int lastShowcase = -1;
    private float ambientPhase;
    private long ambientTime;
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
        this(context, badge, badge == null ? SupporterBadge.Kind.SUPPORTER : badge.kind, resourcesProvider);
    }

    SupporterSealView(Context context, SupporterBadge badge, SupporterBadge.Kind kind, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.kind = kind;
        outline = switch (kind) {
            case TREE -> CollectibleTreeOutline.OUTLINE;
            case ORBIT -> CollectibleOrbitOutline.OUTLINE;
            default -> SupporterSealGeometry.OUTLINE;
        };
        N = outline.length / 2;
        rings = new float[RINGS][N * 3];
        sideOrder = new int[N * (RINGS - 1)];
        depth = new float[sideOrder.length];
        shade = new int[sideOrder.length];
        bitmap = SupporterSealDrawable.artwork(context, kind);
        backside = SupporterSealDrawable.backside(context, kind);
        number = badge == null ? null : badge.label();
        // Reuse the same Telegram star renderer configured by exteraGram's
        // SupporterArrowView, without importing its branded arrow or GL model.
        int count = switch (SharedConfig.getDevicePerformanceClass()) {
            case SharedConfig.PERFORMANCE_CLASS_HIGH -> 90;
            case SharedConfig.PERFORMANCE_CLASS_AVERAGE -> 50;
            default -> 25;
        };
        snowCount = count >= 90 ? 44 : count >= 50 ? 32 : 22;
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
            if (number != null || kind == SupporterBadge.Kind.TREE) prepareEngraving(bitmap.getWidth(), bitmap.getHeight());
        }
        setClickable(true);
        setFocusable(true);
        setContentDescription(FloatingDockConfig.tr("Объёмная печать materialless. Проведи пальцем, чтобы вращать.",
                "Three-dimensional materialless seal. Drag to rotate."));
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        opening = true;
        lastShowcase = -1;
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
        postDelayed(idleTurn, opening ? 160 : ThreadLocalRandom.current().nextLong(2500, 5201));
    }

    private void startIdleTurn() {
        idlePending = false;
        if (returnPending || !canAutoRotate() || motion != null && motion.isRunning()) return;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        boolean intro = opening;
        opening = false;
        float direction = random.nextBoolean() ? 1f : -1f;
        // Every collectible (including the tree) starts with a full turn.
        // On idle, choose a different motion rather than looping one animation.
        int style;
        if (intro) {
            style = SupporterSealGeometry.TURN;
        } else if (lastShowcase < 0) {
            style = random.nextInt(SupporterSealGeometry.SHOWCASE_COUNT);
        } else {
            int pick = random.nextInt(SupporterSealGeometry.SHOWCASE_COUNT - 1);
            style = pick >= lastShowcase ? pick + 1 : pick;
        }
        lastShowcase = style;
        float tilt = (8f + random.nextFloat() * 9f) * (random.nextBoolean() ? 1f : -1f);
        stopMotion();
        motion = ValueAnimator.ofFloat(0f, 1f);
        motion.setDuration(intro ? 2100 : style == SupporterSealGeometry.DOUBLE_TURN
                ? random.nextLong(3400, 4201) : random.nextLong(2400, 3401));
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(a -> {
            if (!canAutoRotate()) {
                stopMotion();
                yaw = pitch = 0;
                invalidate();
                return;
            }
            float t = (float) a.getAnimatedValue();
            yaw = SupporterSealGeometry.wrap(SupporterSealGeometry.showcaseYaw(style, t, direction));
            pitch = SupporterSealGeometry.showcasePitch(style, t, tilt);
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
        updateAmbient();
        geometry.rotate(yaw, pitch);
        if (kind == SupporterBadge.Kind.TREE) drawSnowflakes(canvas, extent);
        else drawParticles(canvas);
        canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() / 2f);
        canvas.scale(extent * .37f, extent * .37f);
        if (kind == SupporterBadge.Kind.ORBIT) {
            buildOrbit();
            drawOrbit(canvas, orbitFar, false);
        }
        for (int ring = 0; ring < RINGS; ring++) {
            for (int i = 0; i < N; i++) {
                geometry.project(outline[i * 2] * RADIUS[ring],
                        outline[i * 2 + 1] * RADIUS[ring], Z[ring], rings[ring], 3 * i);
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
                int next = (i + 1) % N;
                float x = outline[2 * i], y = outline[2 * i + 1];
                float light = geometry.edgeLight(outline[2 * next] - x, outline[2 * next + 1] - y,
                        RADIUS[ring + 1] - RADIUS[ring], Z[ring + 1] - Z[ring], x, y);
                int base = kind == SupporterBadge.Kind.ORBIT
                        ? (ring == 1 ? 0xff44336c : 0xff8873b8)
                        : ring == 1 ? 0xff794724 : 0xffb77d4b;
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
        if (kind == SupporterBadge.Kind.ORBIT) drawOrbit(canvas, orbitNear, true);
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
        // Retain the artwork's baked detail but illuminate it from the same
        // world-space key that lights the exposed metal/cookie bevels.
        int lighting = Math.round(32f * geometry.normalLight(0f, 0f, front ? 1f : -1f));
        lighting = Math.max(0, Math.min(faceLighting.length - 1, lighting));
        if (faceLighting[lighting] == null) {
            float strength = lighting / 32f;
            int multiply = Math.round(200f + 48f * strength);
            int highlight = Math.round(17f * strength * strength);
            faceLighting[lighting] = new LightingColorFilter(Color.rgb(multiply, multiply, multiply),
                    Color.rgb(highlight, highlight, highlight));
        }
        paint.setColorFilter(faceLighting[lighting]);
        canvas.drawBitmap(face, matrix, paint);
        if (!front && (number != null || kind == SupporterBadge.Kind.TREE)) {
            canvas.save();
            canvas.concat(matrix);
            // The dark well and both inset bevel walls are projected with the rear face.
            paint.setColor(kind == SupporterBadge.Kind.ORBIT ? 0xff1a1033 : 0xff22120b);
            canvas.drawPath(engraving, paint);
            paint.setColor(kind == SupporterBadge.Kind.ORBIT ? 0xff0b071a : 0xff0f0704);
            canvas.drawPath(engravingShadow, paint);
            paint.setColor(kind == SupporterBadge.Kind.ORBIT ? 0xffac99de : 0xff9a663e);
            canvas.drawPath(engravingHighlight, paint);
            canvas.restore();
        }
        paint.setColorFilter(null);
    }

    private void prepareEngraving(float w, float h) {
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.LEFT);
        if (kind == SupporterBadge.Kind.TREE) {
            appendGlyph("2027", w, h * .66f, h * .09f, w * .31f);
            if (number != null) appendGlyph(number, w, h * .57f, h * .09f, w * .40f);
        } else {
            appendGlyph(number, w, h * .5f, h * .115f, w * .41f);
        }
        // Both bevels stay inside the cut, unlike a raised label with exterior shadow.
        float bevel = Math.max(.7f, paint.getTextSize() * .047f);
        Path shifted = new Path(engraving);
        shifted.offset(bevel, bevel);
        engravingShadow.op(engraving, shifted, Path.Op.DIFFERENCE);
        shifted.set(engraving);
        shifted.offset(-bevel, -bevel);
        engravingHighlight.op(engraving, shifted, Path.Op.DIFFERENCE);
    }

    private void appendGlyph(String text, float w, float cy, float textSize, float maxWidth) {
        paint.setTextSize(textSize);
        float measured = paint.measureText(text);
        if (measured > maxWidth) paint.setTextSize(paint.getTextSize() * maxWidth / measured);
        Path glyph = new Path();
        paint.getTextPath(text, 0, text.length(), 0, 0, glyph);
        RectF bounds = new RectF();
        glyph.computeBounds(bounds, true);
        glyph.offset(w * .5f - bounds.centerX(), cy - bounds.centerY());
        engraving.addPath(glyph);
    }

    private void updateAmbient() {
        if (kind == SupporterBadge.Kind.SUPPORTER) return;
        boolean visible = isAttachedToWindow() && isShown() && getWindowVisibility() == VISIBLE
                && getLocalVisibleRect(visibleRect) && MaterialMotion.enabled()
                && (kind != SupporterBadge.Kind.TREE || LiteMode.isEnabled(LiteMode.FLAG_PARTICLES));
        long now = android.os.SystemClock.elapsedRealtime();
        if (visible) {
            float speed = velocity != null || motion != null && motion.isRunning() ? .30f : 1f;
            if (ambientTime != 0) ambientPhase = (ambientPhase + Math.min(40, now - ambientTime) * speed / 4500f) % 1f;
            ambientTime = now;
            postInvalidateOnAnimation();
        } else {
            ambientTime = 0;
        }
    }

    private void drawSnowflakes(Canvas canvas, float extent) {
        if (ambientTime == 0) return;
        ambientPaint.setStyle(Paint.Style.STROKE);
        ambientPaint.setStrokeCap(Paint.Cap.ROUND);
        ambientPaint.setStrokeWidth(dp(.7f));
        for (int i = 0; i < snowCount; i++) {
            // Birth points are distributed over the tree's actual extruded
            // silhouette, not along the top of the screen. The mesh hides
            // flakes until they drift out beyond the branches.
            int point = (i * 53) % N;
            float t = (ambientPhase + i * .381966f) % 1f;
            geometry.project(outline[point * 2] * .96f, outline[point * 2 + 1] * .96f,
                    0f, snowOrigin, 0);
            float nx = snowOrigin[0], ny = snowOrigin[1];
            float radius = Math.max(.10f, (float) Math.hypot(nx, ny));
            float drift = extent * (.13f + .035f * (i % 4)) * t;
            float flutter = extent * .018f * t * (float) Math.sin((t + i * .618f) * Math.PI * 4);
            float x = getWidth() * .5f + extent * .37f * nx
                    + drift * nx / radius - flutter * ny / radius;
            float y = getHeight() * .5f + extent * .37f * ny
                    + drift * ny / radius + flutter * nx / radius + extent * .085f * t * t;
            float r = dp(1.25f + i % 4 * .42f);
            ambientPaint.setColor(i % 5 == 0 ? 0xfff8fbff : 0xffd8edff);
            ambientPaint.setAlpha(Math.round((i % 4 == 0 ? 235 : 180) * (float) Math.sin(t * Math.PI)));
            if (i % 3 == 0) {
                ambientPaint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(x, y, r * .60f, ambientPaint);
                ambientPaint.setStyle(Paint.Style.STROKE);
                continue;
            }
            double spin = i + t * Math.PI * (i % 2 == 0 ? .8 : -.8);
            for (int arm = 0; arm < 3; arm++) {
                double angle = spin + arm * Math.PI / 3;
                float dx = r * (float) Math.cos(angle), dy = r * (float) Math.sin(angle);
                canvas.drawLine(x - dx, y - dy, x + dx, y + dy, ambientPaint);
            }
        }
        ambientPaint.setAlpha(255);
    }

    private void buildOrbit() {
        orbitFar.rewind();
        orbitNear.rewind();
        float spin = ambientPhase * (float) (Math.PI * 2) - .40f;
        float cs = (float) Math.cos(spin), sn = (float) Math.sin(spin);
        for (int i = 0; i <= 72; i++) {
            double a = i * Math.PI * 2 / 72;
            float x = 1.08f * (float) Math.cos(a), y = .43f * (float) Math.sin(a);
            float z = .96f * (float) Math.sin(a);
            geometry.project(x * cs - y * sn, x * sn + y * cs, z, orbitPoints, i * 3);
        }
        for (int i = 0; i < 72; i++) {
            int p = i * 3, q = p + 3;
            float z1 = orbitPoints[p + 2], z2 = orbitPoints[q + 2];
            Path first = z1 < 0 ? orbitFar : orbitNear;
            Path second = z2 < 0 ? orbitFar : orbitNear;
            float x1 = orbitPoints[p], y1 = orbitPoints[p + 1], x2 = orbitPoints[q], y2 = orbitPoints[q + 1];
            first.moveTo(x1, y1);
            if (first == second) {
                first.lineTo(x2, y2);
            } else {
                float t = z1 / (z1 - z2);
                float mx = x1 + (x2 - x1) * t, my = y1 + (y2 - y1) * t;
                first.lineTo(mx, my);
                second.moveTo(mx, my);
                second.lineTo(x2, y2);
            }
        }
    }

    private void drawOrbit(Canvas canvas, Path segment, boolean front) {
        ambientPaint.setStyle(Paint.Style.STROKE);
        ambientPaint.setStrokeCap(Paint.Cap.ROUND);
        ambientPaint.setColor(0xff54476f);
        ambientPaint.setStrokeWidth(.047f);
        canvas.drawPath(segment, ambientPaint);
        ambientPaint.setColor(Color.WHITE);
        ambientPaint.setShader(front ? nearRingLight : farRingLight);
        ambientPaint.setStrokeWidth(.028f);
        canvas.drawPath(segment, ambientPaint);
        ambientPaint.setShader(null);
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
        float f = .55f + light * .77f;
        return Color.rgb(Math.min(255, Math.round(Color.red(base) * f)),
                Math.min(255, Math.round(Color.green(base) * f)), Math.min(255, Math.round(Color.blue(base) * f)));
    }
}
