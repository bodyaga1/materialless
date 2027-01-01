package app.exteraless.badges;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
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
import android.os.Build;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

import java.util.Arrays;
import java.util.concurrent.ThreadLocalRandom;

import app.exteraless.appearance.MaterialMotion;
import app.exteraless.appearance.FloatingDockConfig;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;
import androidx.core.graphics.ColorUtils;

import static org.telegram.messenger.AndroidUtilities.dp;

/** A real extruded, beveled mesh with two textured faces and perspective projection.
 * Canvas renders the mesh without a separate GL context or third-party dependency. */
final class SupporterSealView extends FrameLayout {
    private final int N;
    private final float[] outline;
    private final SupporterBadge.Kind kind;
    private final boolean guitar;
    private final boolean miniature, thumbnailOnly;
    private final RectF thumbnailBounds = new RectF();
    private final boolean supporterTier;
    private final boolean smoothEdge;
    private final float[] meshDepth;
    private static final int RINGS = 4;
    private static final float[] Z = {SupporterSealGeometry.HALF_DEPTH, .065f, -.065f, -SupporterSealGeometry.HALF_DEPTH};
    // Thin metal/glazed cookie: a smooth lip and a shallow plated wall.
    private static final float[] TIER_Z = {.092f, .076f, -.076f, -.092f};
    private static final float[] RADIUS = {1f, 1.018f, 1.018f, 1f};
    private final GuitarEdgeGeometry guitarEdge;
    private final float[] guitarVertices;
    private final int[] guitarColors;
    private final short[] guitarTriangles;
    private final SupporterSealGeometry geometry = new SupporterSealGeometry();
    private final float[][] rings;
    private final float[] corners = new float[12], destination = new float[8], source = new float[8];
    private final int[] sideOrder;
    private final float[] depth;
    private final int[] shade;
    private final Bitmap bitmap, backside;
    private final SealReflection frontReflection, rearReflection;
    private final ClaudeOrangeFrames claudeFrames;
    private final CollectibleModelFrames collectibleFrames;
    private final ClaudeOrangeModelView claudeModel;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final Path engraving = new Path(), engravingShadow = new Path(), engravingHighlight = new Path();
    private final Matrix matrix = new Matrix();
    private final Path orbitFar = new Path(), orbitNear = new Path();
    private final float[] orbitPoints = new float[73 * 3];
    private final Paint ambientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LightingColorFilter[] faceLighting = new LightingColorFilter[33];
    private final LinearGradient farRingLight = new LinearGradient(-1, -1, 1, 1,
            new int[]{0xffe6e9f4, 0xffa6adc8, 0xff666b87}, null, Shader.TileMode.CLAMP);
    private final LinearGradient nearRingLight = new LinearGradient(-1, -1, 1, 1,
            new int[]{0xfffafcff, 0xffcbd3e6, 0xff8a91b2}, null, Shader.TileMode.CLAMP);
    private final float[] snowOrigins, snowAge;
    private final int snowCount, snowSteadyCount;
    private float ambientSpeed = 1f;
    private int lastShowcase = -1;
    private float ambientPhase, ambientElapsed;
    private long ambientTime;
    private final String number;
    private final SupporterSealGeometry.StarField stars;
    private final Path starGlyph = new Path(), noteGlyph = new Path();
    private final Path crystalGlyph = new Path(), crystalFacet = new Path();
    private final Theme.ResourcesProvider resourcesProvider;
    private boolean automaticMotion, continuousShowcase, celebration, celebrationStarted;
    private static final long RETURN_DELAY_MS = 1400;
    private boolean returnPending, idlePending, opening = true;
    private final Rect visibleRect = new Rect();
    // The sheet can move an already-recorded child display list into view.
    // A pre-draw wakeup starts the clock when it actually enters the viewport,
    // even if Android never calls this child's onDraw during the translation.
    private final ViewTreeObserver.OnPreDrawListener ambientWakeup = () -> {
        wakeAmbient();
        wakeCelebration();
        return true;
    };
    private final Runnable idleTurn = this::startIdleTurn;
    private final Runnable returnToFront = () -> {
        returnPending = false;
        if (!isAttachedToWindow() || this.velocity != null) return;
        returnHome();
    };
    private float yaw, pitch, downX, downY, lastX, lastY;
    private boolean dragging, modelManualGesture;
    private VelocityTracker velocity;
    private ValueAnimator motion;

    SupporterSealView(Context context, SupporterBadge badge, Theme.ResourcesProvider resourcesProvider) {
        this(context, badge, badge == null ? SupporterBadge.Kind.SUPPORTER : badge.kind, resourcesProvider);
    }

    SupporterSealView(Context context, SupporterBadge badge, SupporterBadge.Kind kind, Theme.ResourcesProvider resourcesProvider) {
        this(context, badge, kind, resourcesProvider, false);
    }

    SupporterSealView(Context context, SupporterBadge badge, SupporterBadge.Kind kind, Theme.ResourcesProvider resourcesProvider, boolean miniature) {
        this(context, badge, kind, resourcesProvider, miniature, false);
    }

    /** Static front artwork with the exact native per-kind particles, no mesh or rotating model. */
    static SupporterSealView thumbnail(Context context, SupporterBadge.Kind kind, Theme.ResourcesProvider resourcesProvider) {
        return new SupporterSealView(context, null, kind, resourcesProvider, true, true);
    }

    private SupporterSealView(Context context, SupporterBadge badge, SupporterBadge.Kind kind,
                             Theme.ResourcesProvider resourcesProvider, boolean miniature, boolean thumbnailOnly) {
        super(context);
        this.miniature = miniature;
        this.thumbnailOnly = thumbnailOnly;
        setWillNotDraw(false);
        this.kind = kind;
        guitar = kind == SupporterBadge.Kind.GUITAR_YUI || kind == SupporterBadge.Kind.GUITAR_MIO
                || kind == SupporterBadge.Kind.GUITAR_AZUSA;
        supporterTier = kind == SupporterBadge.Kind.SUPPORTER_SILVER
                || kind == SupporterBadge.Kind.SUPPORTER_GOLD || kind == SupporterBadge.Kind.SUPPORTER_DIAMOND;
        smoothEdge = guitar || supporterTier;
        meshDepth = guitar ? GuitarEdgeGeometry.Z : supporterTier ? TIER_Z : Z;
        this.resourcesProvider = resourcesProvider;
        outline = switch (kind) {
            case TREE -> CollectibleTreeOutline.OUTLINE;
            case ORBIT -> CollectibleOrbitOutline.OUTLINE;
            case GUITAR_YUI -> CollectibleGuitarOutline.YUI;
            case GUITAR_MIO -> CollectibleGuitarOutline.MIO;
            case GUITAR_AZUSA -> CollectibleGuitarOutline.AZUSA;
            case PIONEER -> CollectiblePioneerOutline.OUTLINE;
            case SUPPORTER, SUPPORTER_SILVER, SUPPORTER_GOLD, SUPPORTER_DIAMOND -> SupporterSealGeometry.OUTLINE;
            case END_CRYSTAL, TOTEM, SKIPPY, GOLDEN_APPLE, CLAUDE_ORANGE -> new float[]{-1f,-.79f, 1f,-.79f, 1f,.79f, -1f,.79f};
        };
        N = outline.length / 2;
        guitarEdge = smoothEdge && !thumbnailOnly ? new GuitarEdgeGeometry(outline) : null;
        guitarVertices = smoothEdge && !thumbnailOnly ? new float[RINGS * N * 2] : null;
        guitarColors = smoothEdge && !thumbnailOnly ? new int[RINGS * N] : null;
        guitarTriangles = smoothEdge && !thumbnailOnly ? new short[(RINGS - 1) * N * 6] : null;
        rings = thumbnailOnly ? null : new float[RINGS][N * 3];
        sideOrder = thumbnailOnly ? null : new int[N * (RINGS - 1)];
        depth = thumbnailOnly ? null : new float[sideOrder.length];
        shade = thumbnailOnly ? null : new int[sideOrder.length];
        bitmap = thumbnailOnly ? SupporterSealDrawable.thumbnail(context, kind) : SupporterSealDrawable.artwork(context, kind);
        backside = thumbnailOnly ? null : SupporterSealDrawable.backside(context, kind);
        claudeFrames = !thumbnailOnly && kind == SupporterBadge.Kind.CLAUDE_ORANGE ? new ClaudeOrangeFrames(this, bitmap, backside) : null;
        collectibleFrames = !thumbnailOnly && kind.isModelCollectible() ? new CollectibleModelFrames(this, kind, bitmap, miniature) : null;
        // Large Claude seals render the original mesh directly on the GPU.
        // Orbit miniatures reuse the tiny atlas to avoid extra EGL contexts.
        claudeModel = claudeFrames != null && !miniature ? new ClaudeOrangeModelView(context, this::invalidate) : null;
        if (claudeModel != null) addView(claudeModel, new FrameLayout.LayoutParams(-1, -1));
        frontReflection = thumbnailOnly || bitmap == null || claudeFrames != null || collectibleFrames != null ? null : new SealReflection(bitmap, kind);
        rearReflection = backside == null || claudeFrames != null || collectibleFrames != null ? null : new SealReflection(backside, kind);
        number = badge == null ? null : badge.label();
        // A bounded reusable field: small twinkles, not a second animated GL object.
        int count = switch (SharedConfig.getDevicePerformanceClass()) {
            case SharedConfig.PERFORMANCE_CLASS_HIGH -> 90;
            case SharedConfig.PERFORMANCE_CLASS_AVERAGE -> 50;
            default -> 25;
        };
        snowSteadyCount = miniature ? (count >= 90 ? 22 : count >= 50 ? 16 : 12)
                : count >= 90 ? 72 : count >= 50 ? 52 : 32;
        snowCount = snowSteadyCount + (thumbnailOnly ? 0 : miniature ? 12 : count >= 90 ? 80 : count >= 50 ? 56 : 36);
        snowOrigins = new float[snowCount * 3];
        snowAge = new float[snowCount];
        Arrays.fill(snowAge, -1f);
        stars = kind == SupporterBadge.Kind.TREE ? null : kind.isModelCollectible()
                ? new SupporterSealGeometry.StarField(miniature ? 10 : 24, miniature ? 6 : 16)
                : new SupporterSealGeometry.StarField(
                miniature ? (count >= 90 ? 22 : count >= 50 ? 16 : 12) : count >= 90 ? 110 : count >= 50 ? 76 : 44,
                thumbnailOnly ? 0 : miniature ? 16 : count >= 90 ? 150 : count >= 50 ? 100 : 60);
        // Thin, tapered four-point stars like the existing status sparkles.
        starGlyph.moveTo(0f, -1f);
        starGlyph.lineTo(.18f, -.18f);
        starGlyph.lineTo(1f, 0f);
        starGlyph.lineTo(.18f, .18f);
        starGlyph.lineTo(0f, 1f);
        starGlyph.lineTo(-.18f, .18f);
        starGlyph.lineTo(-1f, 0f);
        starGlyph.lineTo(-.18f, -.18f);
        starGlyph.close();
        if (kind == SupporterBadge.Kind.SUPPORTER_DIAMOND) {
            // A slim cut-glass rhombus with a separate illuminated upper
            // face. No glow sprites or filters that could obscure the seal.
            crystalGlyph.moveTo(0f, -1.20f);
            crystalGlyph.lineTo(.72f, -.34f);
            crystalGlyph.lineTo(.56f, .52f);
            crystalGlyph.lineTo(0f, 1.16f);
            crystalGlyph.lineTo(-.56f, .52f);
            crystalGlyph.lineTo(-.72f, -.34f);
            crystalGlyph.close();
            crystalFacet.moveTo(0f, -1.20f);
            crystalFacet.lineTo(.72f, -.34f);
            crystalFacet.lineTo(0f, .16f);
            crystalFacet.lineTo(-.72f, -.34f);
            crystalFacet.close();
        }
        // An occasional tiny note silhouette among the sparks. No sound is played.
        if (guitar) {
            noteGlyph.addOval(-.80f, .19f, .15f, .94f, Path.Direction.CW);
            noteGlyph.addRoundRect(-.06f, -.94f, .14f, .65f, .10f, .10f, Path.Direction.CW);
            noteGlyph.moveTo(.10f, -.94f);
            noteGlyph.cubicTo(.26f, -.61f, .91f, -.68f, .66f, -.12f);
            noteGlyph.cubicTo(.60f, -.42f, .32f, -.41f, .10f, -.63f);
            noteGlyph.close();
        }
        if (bitmap != null) {
            source[2] = source[4] = bitmap.getWidth();
            source[5] = source[7] = bitmap.getHeight();
            if (!thumbnailOnly && collectibleFrames == null && claudeFrames == null && (number != null || kind == SupporterBadge.Kind.TREE)) prepareEngraving(bitmap.getWidth(), bitmap.getHeight());
        }
        setClickable(!thumbnailOnly);
        setFocusable(!thumbnailOnly);
        setContentDescription(FloatingDockConfig.tr("Объёмная печать materialless. Проведи пальцем, чтобы вращать.",
                "Three-dimensional materialless seal. Drag to rotate."));
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        opening = true;
        celebrationStarted = false;
        if (celebration && MaterialMotion.enabled()) {
            setScaleX(.76f);
            setScaleY(.76f);
        }
        lastShowcase = -1;
        yaw = pitch = 0;
        resetAmbient();
        getViewTreeObserver().addOnPreDrawListener(ambientWakeup);
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(ambientWakeup);
        if (claudeFrames != null) claudeFrames.release();
        if (collectibleFrames != null) collectibleFrames.release();
        if (celebration) {
            animate().cancel();
            setScaleX(1f);
            setScaleY(1f);
        }
        removeCallbacks(returnToFront);
        returnPending = false;
        cancelIdleTurn();
        stopMotion();
        finishTouch();
        resetAmbient();
        super.onDetachedFromWindow();
    }

    private void scheduleReturn() {
        removeCallbacks(returnToFront);
        returnPending = true;
        postDelayed(returnToFront, RETURN_DELAY_MS);
    }

    private boolean canAutoRotate() {
        return !thumbnailOnly && isAttachedToWindow() && isShown() && getWindowVisibility() == VISIBLE
                && MaterialMotion.enabled() && getLocalVisibleRect(visibleRect) && velocity == null
                && (claudeFrames == null || (claudeModel != null && !claudeModel.hasFailed()
                    ? claudeModel.isReady() : claudeFrames.readyForSpin()));
    }

    private void cancelIdleTurn() {
        removeCallbacks(idleTurn);
        idlePending = false;
    }

    boolean isMiniature() { return miniature; }

    void setCelebration() { celebration = true; }

    void setDetailPreview() {
        if (collectibleFrames != null) collectibleFrames.setDetailPreview();
    }

    void setContinuousShowcase(boolean continuous) {
        continuousShowcase = continuous;
    }

    private void maybeScheduleIdleTurn() {
        if (collectibleFrames != null || idlePending || returnPending || velocity != null || motion != null && motion.isRunning()
                || !canAutoRotate()) return;
        idlePending = true;
        postDelayed(idleTurn, opening ? 160 : continuousShowcase ? 16
                : ThreadLocalRandom.current().nextLong(2500, 5201));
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
        int styleCount = claudeFrames != null ? 3 : kind == SupporterBadge.Kind.TREE
                ? SupporterSealGeometry.CLASSIC_SHOWCASE_COUNT : SupporterSealGeometry.SHOWCASE_COUNT;
        int style;
        if (intro) {
            style = SupporterSealGeometry.TURN;
        } else if (lastShowcase < 0) {
            style = random.nextInt(styleCount);
        } else {
            int pick = random.nextInt(styleCount - 1);
            style = pick >= lastShowcase ? pick + 1 : pick;
        }
        lastShowcase = style;
        float tilt = (8f + random.nextFloat() * 9f) * (random.nextBoolean() ? 1f : -1f);
        stopMotion();
        automaticMotion = true;
        motion = ValueAnimator.ofFloat(0f, 1f);
        motion.setDuration(claudeFrames != null ? SupporterSealGeometry.CLAUDE_SHOWCASE_MS
                : intro ? 2100 : style == SupporterSealGeometry.DOUBLE_TURN
                || style == SupporterSealGeometry.FEINT || style == SupporterSealGeometry.TUMBLE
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
            yaw = SupporterSealGeometry.wrap(claudeFrames != null
                    ? SupporterSealGeometry.claudeShowcaseYaw(style, t, direction)
                    : SupporterSealGeometry.showcaseYaw(style, t, direction));
            // Miniatures use discrete pitch atlases; keep auto-rotation on one
            // atlas to avoid an abrupt 25-degree jump around the avatar.
            pitch = claudeFrames == null ? SupporterSealGeometry.showcasePitch(style, t, tilt)
                    : claudeModel != null && claudeModel.isReady() ? SupporterSealGeometry.claudeShowcasePitch(t, tilt) : 0f;
            invalidate();
        });
        motion.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                // A manual cancellation clears automaticMotion before cancel().
                // Only a completed automatic turn may schedule the next one.
                if (automaticMotion && motion == animation) {
                    motion = null;
                    automaticMotion = false;
                    maybeScheduleIdleTurn();
                }
            }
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
            resetAmbient();
        } else {
            invalidate();
        }
    }

    private void returnHome() {
        if (MaterialMotion.enabled() && isAttachedToWindow() && isShown()
                && getWindowVisibility() == VISIBLE && getLocalVisibleRect(visibleRect)) {
            animateRotation(yaw, pitch, SupporterSealGeometry.nearestRest(yaw),
                    SupporterSealGeometry.nearestRest(pitch), claudeFrames != null || collectibleFrames != null ? 950 : 580);
        } else {
            stopMotion();
            yaw = pitch = 0;
            invalidate();
        }
    }

    private void stopMotion() {
        automaticMotion = false;
        if (motion != null) {
            motion.cancel();
            motion = null;
        }
    }

    private void animateRotation(float fromYaw, float fromPitch, float toYaw, float toPitch, long millis) {
        stopMotion();
        motion = ValueAnimator.ofFloat(0, 1);
        motion.setDuration(millis);
        motion.setInterpolator((claudeFrames != null || collectibleFrames != null) && millis == 950
                ? new android.view.animation.AccelerateDecelerateInterpolator() : new DecelerateInterpolator(1.7f));
        motion.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            yaw = SupporterSealGeometry.wrap(fromYaw + (toYaw - fromYaw) * t);
            pitch = SupporterSealGeometry.wrap(fromPitch + (toPitch - fromPitch) * t);
            invalidate();
        });
        motion.start();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (thumbnailOnly) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                removeCallbacks(returnToFront);
                returnPending = false;
                cancelIdleTurn();
                opening = false;
                stopMotion();
                finishTouch();
                // Model seals offer horizontal orbit controls. Let a vertical
                // swipe scroll/dismiss the parent rather than consuming it as a dead pitch gesture.
                if (getParent() != null && collectibleFrames == null) getParent().requestDisallowInterceptTouchEvent(true);
                velocity = VelocityTracker.obtain();
                velocity.addMovement(event);
                downX = lastX = event.getX();
                downY = lastY = event.getY();
                dragging = false;
                modelManualGesture = collectibleFrames != null && collectibleFrames.hasManualPose();
                if (collectibleFrames != null) collectibleFrames.prepareForTouch(Math.min(getWidth(), getHeight()));
                return true;
            case MotionEvent.ACTION_MOVE:
                if (velocity == null) return false;
                if (event.getPointerCount() != 1) {
                    finishTouch();
                    if (collectibleFrames == null || modelManualGesture) scheduleReturn();
                    return true;
                }
                velocity.addMovement(event);
                float x = event.getX(), y = event.getY();
                if (!dragging && Math.hypot(x - downX, y - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    if (collectibleFrames != null && Math.abs(y - downY) > Math.abs(x - downX)) {
                        finishTouch();
                        if (modelManualGesture) scheduleReturn();
                        return false;
                    }
                    dragging = true;
                    if (collectibleFrames != null) {
                        // Only freeze the actual displayed model after the touch
                        // exceeds slop; a tap or vertical scroll keeps idle motion.
                        yaw = collectibleFrames.beginManual(yaw, Math.min(getWidth(), getHeight()));
                        modelManualGesture = true;
                        lastX = downX;
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    }
                }
                if (dragging) {
                    float yawSensitivity = collectibleFrames == null ? 280f : 180f;
                    yaw = SupporterSealGeometry.wrap(yaw + (x - lastX) * yawSensitivity / Math.max(1, getWidth()));
                    if (collectibleFrames == null) {
                        pitch = SupporterSealGeometry.wrap(pitch - (y - lastY) * (claudeFrames != null ? 360f : 280f) / Math.max(1, getHeight()));
                    }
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
                        if (collectibleFrames != null) {
                            // A short, bounded fling instead of a jarring half/full turn.
                            dyaw = Math.max(-48f, Math.min(48f, dyaw * .45f));
                            dpitch = 0f;
                        } else if (claudeFrames != null) {
                            dyaw = SupporterSealGeometry.claudeFlingDelta(dyaw);
                            dpitch = SupporterSealGeometry.claudeFlingDelta(dpitch);
                        }
                        if (Math.abs(dyaw) + Math.abs(dpitch) > 4f) {
                            animateRotation(yaw, pitch, yaw + dyaw, pitch + dpitch,
                                    claudeFrames != null ? 500 : collectibleFrames == null ? 450 : 300);
                        }
                    } else if (!dragging) {
                        finishTouch();
                        performClick();
                        return true;
                    }
                }
                finishTouch();
                if (collectibleFrames == null || modelManualGesture) scheduleReturn();
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                finishTouch();
                if (collectibleFrames == null || modelManualGesture) scheduleReturn();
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
        if (!thumbnailOnly && getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
    }

    @Override public boolean performClick() {
        if (thumbnailOnly) return false;
        super.performClick();
        removeCallbacks(returnToFront);
        returnPending = false;
        cancelIdleTurn();
        opening = false;
        if (collectibleFrames == null || modelManualGesture) returnHome();
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float extent = Math.min(getWidth(), getHeight());
        if (bitmap == null || extent <= 0) return;
        maybeScheduleIdleTurn();
        geometry.rotate(yaw, pitch);
        updateAmbient();
        if (kind == SupporterBadge.Kind.TREE) {
            drawSnowflakes(canvas, extent);
            if (celebration) drawCelebration(canvas, extent);
        } else drawParticles(canvas);
        if (thumbnailOnly) {
            drawThumbnail(canvas, extent);
            return;
        }
        if (collectibleFrames != null) {
            boolean idle = !dragging && !returnPending && (motion == null || !motion.isRunning())
                    && !(velocity != null && collectibleFrames.hasManualPose());
            if (idle && velocity == null) modelManualGesture = false;
            collectibleFrames.draw(canvas, yaw, extent, idle, ambientVisible());
            return;
        }
        if (claudeFrames != null) {
            if (claudeModel == null || claudeModel.hasFailed()) {
                claudeFrames.draw(canvas, yaw, pitch, extent);
            } else {
                claudeModel.pose(yaw, pitch);
                if (!claudeModel.isReady()) claudeFrames.drawStatic(canvas, extent);
            }
            return;
        }
        canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() / 2f);
        canvas.scale(extent * .37f, extent * .37f);
        if (kind == SupporterBadge.Kind.ORBIT) {
            buildOrbit();
            drawOrbit(canvas, orbitFar, false);
        }
        for (int ring = 0; ring < RINGS; ring++) {
            for (int i = 0; i < N; i++) {
                float x = smoothEdge ? guitarEdge.x(ring, i) : outline[i * 2] * RADIUS[ring];
                float y = smoothEdge ? guitarEdge.y(ring, i) : outline[i * 2 + 1] * RADIUS[ring];
                geometry.project(x, y, meshDepth[ring], rings[ring], 3 * i);
                if (smoothEdge) {
                    int vertex = ring * N + i;
                    guitarVertices[vertex * 2] = rings[ring][i * 3];
                    guitarVertices[vertex * 2 + 1] = rings[ring][i * 3 + 1];
                    guitarColors[vertex] = mixShade(guitarEdgeColor(ring), guitarEdge.light(geometry, ring, i));
                }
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
                if (!smoothEdge) {
                    int next = (i + 1) % N;
                    float x = outline[2 * i], y = outline[2 * i + 1];
                    float light = geometry.edgeLight(outline[2 * next] - x, outline[2 * next + 1] - y,
                            RADIUS[ring + 1] - RADIUS[ring], meshDepth[ring + 1] - meshDepth[ring], x, y);
                    int base = switch (kind) {
                        case ORBIT -> ring == 1 ? 0xff44336c : 0xff8873b8;
                        case PIONEER -> ring == 1 ? 0xff795022 : 0xffd9a95e;
                        default -> ring == 1 ? 0xff794724 : 0xffb77d4b;
                    };
                    shade[id] = mixShade(base, light);
                }
                int at = visible++;
                while (at > 0 && depth[sideOrder[at - 1]] > depth[id]) {
                    sideOrder[at] = sideOrder[at - 1]; at--;
                }
                sideOrder[at] = id;
            }
        }
        if (smoothEdge && (!canvas.isHardwareAccelerated() || Build.VERSION.SDK_INT >= 29)) {
            // A single, depth-ordered, shared-vertex mesh gives continuous
            // interpolated lighting. Independent stroked quads used to leave
            // vertical stripes along the neck and body during rotation.
            for (int j = 0; j < visible; j++) {
                int id = sideOrder[j];
                GuitarEdgeGeometry.quad(guitarTriangles, j * 6, id / N, id % N, N);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            if (visible > 0) canvas.drawVertices(Canvas.VertexMode.TRIANGLES, guitarVertices.length, guitarVertices, 0,
                    null, 0, guitarColors, 0, guitarTriangles, 0, visible * 6, paint);
        } else {
            for (int j = 0; j < visible; j++) {
                int id = sideOrder[j], ring = id / N, i = id % N;
                int p = i * 3, q = ((i + 1) % N) * 3;
                float[] a = rings[ring], b = rings[ring + 1];
                path.rewind();
                path.moveTo(a[p], a[p + 1]); path.lineTo(b[p], b[p + 1]);
                path.lineTo(b[q], b[q + 1]); path.lineTo(a[q], a[q + 1]); path.close();
                if (smoothEdge) {
                    int next = (i + 1) % N;
                    int near = ColorUtils.blendARGB(guitarColors[ring * N + i], guitarColors[ring * N + next], .5f);
                    int far = ColorUtils.blendARGB(guitarColors[(ring + 1) * N + i], guitarColors[(ring + 1) * N + next], .5f);
                    paint.setColor(ColorUtils.blendARGB(near, far, .5f));
                } else paint.setColor(shade[id]);
                paint.setStyle(Paint.Style.FILL_AND_STROKE);
                paint.setStrokeWidth(.003f); // seal subpixel gaps between adjoining faces
                canvas.drawPath(path, paint);
            }
        }
        paint.setStyle(Paint.Style.FILL);
        float facing = geometry.frontFacing();
        if (Math.abs(facing) > .003f) {
            if (smoothEdge) drawGuitarFaceUnderlay(canvas, facing > 0);
            drawFace(canvas, facing > 0);
        }
        if (kind == SupporterBadge.Kind.ORBIT) drawOrbit(canvas, orbitNear, true);
        canvas.restore();
    }

    /** Seal the shared face/side boundary beneath the transparent bitmap
     * fringe. One AA path, not separately stroked wall polygons. */
    private void drawGuitarFaceUnderlay(Canvas canvas, boolean front) {
        float[] rim = rings[front ? 0 : RINGS - 1];
        path.rewind();
        path.moveTo(rim[0], rim[1]);
        for (int i = 1; i < N; i++) path.lineTo(rim[i * 3], rim[i * 3 + 1]);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(mixShade(guitarEdgeColor(front ? 0 : RINGS - 1),
                geometry.normalLight(0f, 0f, front ? 1f : -1f)));
        canvas.drawPath(path, paint);
    }

    private void drawThumbnail(Canvas canvas, float extent) {
        final float half = extent * .40f;
        final float cx = getWidth() * .5f, cy = getHeight() * .5f;
        thumbnailBounds.set(cx - half, cy - half, cx + half, cy + half);
        canvas.drawBitmap(bitmap, null, thumbnailBounds, paint);
    }

    /** Wood/lacquer transitions smoothly from the rounded face lip to the
     * body wall; neighbouring bevel and wall vertices use the same colors. */
    private int guitarEdgeColor(int ring) {
        boolean lip = ring == 0 || ring == RINGS - 1;
        return switch (kind) {
            case GUITAR_YUI -> lip ? 0xff9a5637 : 0xff562622;
            case GUITAR_MIO -> lip ? 0xff594133 : 0xff32251f;
            case GUITAR_AZUSA -> lip ? 0xff85374b : 0xff4c1229;
            case SUPPORTER_SILVER -> lip ? 0xffdde1e6 : 0xff878b92;
            case SUPPORTER_GOLD -> lip ? 0xffe6ba63 : 0xffa96923;
            case SUPPORTER_DIAMOND -> lip ? 0xffc7eaf6 : 0xff5996ba;
            default -> 0xff794724;
        };
    }

    private void drawFace(Canvas canvas, boolean front) {
        float z = front ? meshDepth[0] : meshDepth[3], direction = front ? 1f : -1f;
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
        float normalZ = front ? 1f : -1f;
        float diffuse = geometry.normalLight(0f, 0f, normalZ);
        float specular = kind == SupporterBadge.Kind.SUPPORTER ? 0f
                : geometry.normalSpecular(0f, 0f, normalZ, kind == SupporterBadge.Kind.TREE ? 8f
                        : kind == SupporterBadge.Kind.SUPPORTER_DIAMOND ? 32f
                        : kind == SupporterBadge.Kind.SUPPORTER_GOLD ? 18f
                        : kind == SupporterBadge.Kind.SUPPORTER_SILVER ? 24f : guitar ? 26f : 20f);
        // Clear-coated guitar lacquer receives a stronger, tighter moving highlight.
        boolean polished = guitar || supporterTier || kind == SupporterBadge.Kind.PIONEER;
        int lighting = Math.round(32f * (polished ? .76f * diffuse + .24f * specular : .90f * diffuse + .10f * specular));
        lighting = Math.max(0, Math.min(faceLighting.length - 1, lighting));
        if (faceLighting[lighting] == null) {
            // Warm bounced light on baked dough, gentle cool glaze on the tree
            // and cool silver on Orbit. Preserve existing texture contrast.
            float strength = lighting / 32f;
            int multiply = Math.round(208f + 39f * strength);
            int lacquerMultiply = Math.round(206f + 44f * strength);
            float highlight = strength * strength;
            faceLighting[lighting] = switch (kind) {
                case TREE -> new LightingColorFilter(Color.rgb(multiply - 3, multiply, multiply + 2),
                        Color.rgb(Math.round(9f * highlight), Math.round(13f * highlight), Math.round(12f * highlight)));
                case ORBIT -> new LightingColorFilter(Color.rgb(multiply - 7, multiply - 2, multiply + 4),
                        Color.rgb(Math.round(11f * highlight), Math.round(14f * highlight), Math.round(17f * highlight)));
                case GUITAR_YUI -> new LightingColorFilter(Color.rgb(lacquerMultiply + 3, lacquerMultiply, lacquerMultiply - 3),
                        Color.rgb(Math.round(27f * highlight), Math.round(22f * highlight), Math.round(16f * highlight)));
                case GUITAR_MIO -> new LightingColorFilter(Color.rgb(lacquerMultiply + 1, lacquerMultiply, lacquerMultiply - 2),
                        Color.rgb(Math.round(21f * highlight), Math.round(24f * highlight), Math.round(28f * highlight)));
                case GUITAR_AZUSA -> new LightingColorFilter(Color.rgb(lacquerMultiply + 3, lacquerMultiply - 2, lacquerMultiply),
                        Color.rgb(Math.round(26f * highlight), Math.round(20f * highlight), Math.round(24f * highlight)));
                case PIONEER -> new LightingColorFilter(Color.rgb(lacquerMultiply + 3, lacquerMultiply, lacquerMultiply - 1),
                        Color.rgb(Math.round(28f * highlight), Math.round(24f * highlight), Math.round(15f * highlight)));
                case SUPPORTER_SILVER -> new LightingColorFilter(Color.rgb(lacquerMultiply, lacquerMultiply, lacquerMultiply + 1),
                        Color.rgb(Math.round(29f * highlight), Math.round(30f * highlight), Math.round(32f * highlight)));
                case SUPPORTER_GOLD -> new LightingColorFilter(Color.rgb(lacquerMultiply + 3, lacquerMultiply, lacquerMultiply - 3),
                        Color.rgb(Math.round(31f * highlight), Math.round(25f * highlight), Math.round(14f * highlight)));
                case SUPPORTER_DIAMOND -> new LightingColorFilter(Color.rgb(lacquerMultiply - 4, lacquerMultiply, lacquerMultiply + 5),
                        Color.rgb(Math.round(24f * highlight), Math.round(30f * highlight), Math.round(36f * highlight)));
                default -> new LightingColorFilter(Color.rgb(multiply + 5, multiply, multiply - 5),
                        Color.rgb(Math.round(11f * highlight), Math.round(7f * highlight), Math.round(3f * highlight)));
            };
        }
        paint.setColorFilter(faceLighting[lighting]);
        canvas.drawBitmap(face, matrix, paint);
        // Reflections are projected with this exact face, underneath the
        // engraved number. The separate brush never alters the old lighting filter.
        SealReflection reflection = front ? frontReflection : rearReflection;
        if (reflection != null) reflection.draw(canvas, matrix, geometry, front, ambientPhase);
        if (!front && (number != null || kind == SupporterBadge.Kind.TREE)) {
            canvas.save();
            canvas.concat(matrix);
            // The dark well and both inset bevel walls are projected with the rear face.
            paint.setColor(guitar ? 0xff201219 : kind == SupporterBadge.Kind.ORBIT ? 0xff1a1033 : kind == SupporterBadge.Kind.PIONEER ? 0xff061d21
                    : kind == SupporterBadge.Kind.SUPPORTER_SILVER ? 0xff555a64
                    : kind == SupporterBadge.Kind.SUPPORTER_GOLD ? 0xff815017
                    : kind == SupporterBadge.Kind.SUPPORTER_DIAMOND ? 0xff315f83 : 0xff22120b);
            canvas.drawPath(engraving, paint);
            paint.setColor(guitar ? 0xff100a0d : kind == SupporterBadge.Kind.ORBIT ? 0xff0b071a : kind == SupporterBadge.Kind.PIONEER ? 0xff031014
                    : kind == SupporterBadge.Kind.SUPPORTER_SILVER ? 0xff2b2e35
                    : kind == SupporterBadge.Kind.SUPPORTER_GOLD ? 0xff492708
                    : kind == SupporterBadge.Kind.SUPPORTER_DIAMOND ? 0xff15375a : 0xff0f0704);
            canvas.drawPath(engravingShadow, paint);
            paint.setColor(switch (kind) {
                case ORBIT -> 0xffac99de;
                case GUITAR_YUI -> 0xffd6a063;
                case GUITAR_MIO -> 0xffb5a090;
                case GUITAR_AZUSA -> 0xffd58f9e;
                case PIONEER -> 0xffd5b77c;
                case SUPPORTER_SILVER -> 0xfff3f5f8;
                case SUPPORTER_GOLD -> 0xfff4ce81;
                case SUPPORTER_DIAMOND -> 0xffd8f6ff;
                default -> 0xff9a663e;
            });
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
        } else if (kind == SupporterBadge.Kind.GUITAR_YUI || kind == SupporterBadge.Kind.GUITAR_MIO
                || kind == SupporterBadge.Kind.GUITAR_AZUSA) {
            float[] anchor = switch (kind) {
                case GUITAR_YUI -> CollectibleGuitarOutline.YUI_ENGRAVING;
                case GUITAR_MIO -> CollectibleGuitarOutline.MIO_ENGRAVING;
                default -> CollectibleGuitarOutline.AZUSA_ENGRAVING;
            };
            appendGlyphAt(number, w * anchor[0], h * anchor[1], h * anchor[3], w * anchor[2]);
        } else if (kind == SupporterBadge.Kind.PIONEER) {
            appendGlyph(number, w, h * .5f, h * .10f, w * .33f);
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
        appendGlyphAt(text, w * .5f, cy, textSize, maxWidth);
    }

    private void appendGlyphAt(String text, float cx, float cy, float textSize, float maxWidth) {
        paint.setTextSize(textSize);
        float measured = paint.measureText(text);
        if (measured > maxWidth) paint.setTextSize(paint.getTextSize() * maxWidth / measured);
        Path glyph = new Path();
        paint.getTextPath(text, 0, text.length(), 0, 0, glyph);
        RectF bounds = new RectF();
        glyph.computeBounds(bounds, true);
        glyph.offset(cx - bounds.centerX(), cy - bounds.centerY());
        engraving.addPath(glyph);
    }

    @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (collectibleFrames != null) {
            if (!hasWindowFocus) {
                removeCallbacks(returnToFront);
                returnPending = false;
                stopMotion();
                finishTouch();
                yaw = pitch = 0;
                resetAmbient();
            } else invalidate();
        }
    }

    private void resetAmbient() {
        if (collectibleFrames != null) collectibleFrames.suspend();
        ambientTime = 0;
        ambientElapsed = ambientPhase = 0f;
        ambientSpeed = 1f;
        if (snowAge != null) Arrays.fill(snowAge, -1f);
        if (stars != null) stars.reset(ThreadLocalRandom.current().nextLong());
    }

    private boolean ambientVisible() {
        return isAttachedToWindow() && isShown() && getWindowVisibility() == VISIBLE
                && MaterialMotion.enabled() && getLocalVisibleRect(visibleRect)
                && (collectibleFrames == null || hasWindowFocus());
    }

    private void wakeAmbient() {
        if (ambientVisible()) {
            if (ambientTime == 0 && (collectibleFrames != null || (kind == SupporterBadge.Kind.ORBIT && !thumbnailOnly) || LiteMode.isEnabled(LiteMode.FLAG_PARTICLES))) {
                invalidate();
            }
            maybeScheduleIdleTurn();
        } else if (ambientTime != 0) {
            resetAmbient();
        }
    }

    private void wakeCelebration() {
        if (!celebration || celebrationStarted || !ambientVisible()) return;
        celebrationStarted = true;
        animate().scaleX(1f).scaleY(1f).setDuration(440)
                .setInterpolator(new android.view.animation.OvershootInterpolator(.9f)).start();
    }

    private void updateAmbient() {
        boolean particlesEnabled = LiteMode.isEnabled(LiteMode.FLAG_PARTICLES);
        if (!ambientVisible() || collectibleFrames == null && (kind != SupporterBadge.Kind.ORBIT || thumbnailOnly) && !particlesEnabled) {
            if (ambientTime != 0) resetAmbient();
            return;
        }
        // Independent, clamped frame clock. Manual rotation/inertia eases
        // particles down; the fast opening burst is not cancelled by auto-turn.
        long now = android.os.SystemClock.elapsedRealtime();
        float dt = ambientTime == 0 ? 0f : Math.min(40, Math.max(0, now - ambientTime));
        float targetSpeed = velocity != null || motion != null && motion.isRunning()
                && !automaticMotion ? .20f : 1f;
        ambientSpeed += (targetSpeed - ambientSpeed) * Math.min(1f, dt / 110f);
        ambientElapsed += dt * ambientSpeed;
        ambientPhase = (ambientPhase + dt * ambientSpeed / 4500f) % 1f;
        // Seed visible stars on the very first frame (dt == 0).
        if (stars != null && particlesEnabled) stars.advance(dt, ambientSpeed, geometry, outline);
        ambientTime = now;
        if (collectibleFrames != null && !dragging && (motion == null || !motion.isRunning())) {
            postInvalidateDelayed(33);
        } else {
            postInvalidateOnAnimation();
        }
    }

    private void drawSnowflakes(Canvas canvas, float extent) {
        if (ambientTime == 0) return;
        ambientPaint.setStyle(Paint.Style.STROKE);
        ambientPaint.setStrokeCap(Paint.Cap.ROUND);
        ambientPaint.setStrokeWidth(dp(.7f));
        for (int i = 0; i < snowCount; i++) {
            // Emit from a visible contour on birth, then drift independently of
            // the rotating tree. Existing flakes must not rotate with the mesh.
            int point = (i * 53) % N, p = i * 3;
            boolean burst = i >= snowSteadyCount;
            float t = burst ? .09f + (i * .381966f % 1f) * .28f
                    + ambientElapsed / 1350f : (ambientPhase + i * .381966f) % 1f;
            if (t >= 1f) continue;
            if (snowAge[i] < 0f || t < snowAge[i]) {
                geometry.project(outline[point * 2] * 1.025f, outline[point * 2 + 1] * 1.025f,
                        geometry.frontFacing() > 0 ? Z[0] : Z[3], snowOrigins, p);
            }
            snowAge[i] = t;
            float nx = snowOrigins[p], ny = snowOrigins[p + 1];
            float radius = Math.max(.10f, (float) Math.hypot(nx, ny));
            float drift = extent * (.025f + (.18f + .035f * (i % 4)) * t);
            float flutter = extent * .018f * t * (float) Math.sin((t + i * .618f) * Math.PI * 4);
            float x = getWidth() * .5f + extent * .37f * nx
                    + drift * nx / radius - flutter * ny / radius;
            float y = getHeight() * .5f + extent * .37f * ny
                    + drift * ny / radius + flutter * nx / radius + extent * .055f * t * t;
            float r = dp(1.25f + i % 4 * .42f);
            ambientPaint.setColor(i % 5 == 0 ? 0xfff8fbff : 0xffd8edff);
            // Quick fade-in lets snowfall read even on a stationary front face.
            float fade = Math.min(1f, t / .12f) * Math.min(1f, (1f - t) / .32f);
            ambientPaint.setAlpha(Math.round((i % 4 == 0 ? 235 : 180) * fade));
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

    // One celebratory burst in the claim reveal; ordinary detail screens retain snow only.
    private void drawCelebration(Canvas canvas, float extent) {
        if (ambientTime == 0 || !LiteMode.isEnabled(LiteMode.FLAG_PARTICLES)) return;
        float t = ambientElapsed / 1100f;
        if (t >= 1f) return;
        ambientPaint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 32; i++) {
            double angle = i * Math.PI * .763932;
            float radius = extent * (.22f + t * (.30f + .06f * (i % 3)));
            float x = getWidth() / 2f + radius * (float) Math.cos(angle);
            float y = getHeight() / 2f + radius * (float) Math.sin(angle) + extent * .12f * t * t;
            ambientPaint.setColor(switch (i % 4) {
                case 0 -> 0xffffce72;
                case 1 -> 0xffec8d8a;
                case 2 -> 0xffa4eacb;
                default -> 0xffaecbff;
            });
            ambientPaint.setAlpha(Math.round(230 * Math.min(1f, (1f - t) * 2f)));
            canvas.save();
            canvas.translate(x, y);
            canvas.rotate(i * 35f + t * 280f);
            canvas.drawRect(-dp(1.7f), -dp(3.2f), dp(1.7f), dp(3.2f), ambientPaint);
            canvas.restore();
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
        if (ambientTime == 0 || stars == null || !LiteMode.isEnabled(LiteMode.FLAG_PARTICLES)) return;
        float width = getWidth(), height = getHeight(), extent = Math.min(width, height);
        float spreadX = Math.max(1f, width / extent);
        int color = ColorUtils.blendARGB(
                Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider),
                Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider), .38f);
        if (guitar) {
            int instrumentColor = switch (kind) {
                case GUITAR_YUI -> 0xffffc778;
                case GUITAR_MIO -> 0xffb5d3ff;
                default -> 0xffff9caf;
            };
            color = ColorUtils.blendARGB(color, instrumentColor, .68f);
        } else if (kind.isModelCollectible()) {
            int tint = kind == SupporterBadge.Kind.END_CRYSTAL ? 0xffda9dff
                    : kind == SupporterBadge.Kind.TOTEM ? 0xffb5e478 : 0xffffcf73;
            color = ColorUtils.blendARGB(color, tint, .78f);
        } else if (kind == SupporterBadge.Kind.CLAUDE_ORANGE) {
            color = ColorUtils.blendARGB(color, 0xffffab6b, .84f);
        } else if (kind == SupporterBadge.Kind.PIONEER) {
            color = ColorUtils.blendARGB(color, 0xffffd78d, .72f);
        } else if (kind == SupporterBadge.Kind.SUPPORTER_SILVER) {
            color = ColorUtils.blendARGB(color, 0xffbdc4d0, .74f);
        } else if (kind == SupporterBadge.Kind.SUPPORTER_GOLD) {
            color = ColorUtils.blendARGB(color, 0xffeab54d, .78f);
        } else if (kind == SupporterBadge.Kind.SUPPORTER_DIAMOND) {
            color = ColorUtils.blendARGB(color, 0xff82cbef, .78f);
        }
        ambientPaint.setStyle(Paint.Style.FILL);
        for (SupporterSealGeometry.StarField.Star star : stars.stars) {
            float opacity = star.opacity();
            if (opacity <= .01f) continue;
            float angle = star.angle(), radius = star.radius() * extent;
            float horizontalRadius = (star.originRadius + (star.radius() - star.originRadius) * spreadX * 1.25f) * extent;
            float x = width * .5f + horizontalRadius * (float) Math.cos(angle);
            float y = height * .5f + radius * (float) Math.sin(angle);
            // Conceal only at the view boundary; no hard circular clipping,
            // bloom or bright orbital trails behind the object.
            float edge = Math.min(Math.min(x, width - x), Math.min(y, height - y));
            opacity *= Math.max(0f, Math.min(1f, edge / dp(9f)));
            if (opacity <= .01f) continue;
            ambientPaint.setColor(color);
            ambientPaint.setAlpha(Math.round(255f * opacity));
            float size = dp(star.size) * (.80f + .20f * (float) Math.sin(star.age * 8f + star.phase));
            if (kind.isModelCollectible()) {
                // Pixel sparks suit the Minecraft objects; Skippy gets a
                // small, warm/blue glint rather than a noisy field of stars.
                int tint = switch (kind) {
                    case END_CRYSTAL -> star.index % 3 == 0 ? 0xff9cdeff : 0xffee8dff;
                    case TOTEM -> star.index % 2 == 0 ? 0xffb5f27e : 0xffffce62;
                    case GOLDEN_APPLE -> star.index % 3 == 0 ? 0xffd5a4ff : 0xffffd66b;
                    default -> star.index % 3 == 0 ? 0xff92ccff : 0xffffd788;
                };
                ambientPaint.setColor(tint);
                ambientPaint.setAlpha(Math.round(230f * opacity));
                float pixel = size * (miniature ? .66f : 1.15f);
                if (kind == SupporterBadge.Kind.SKIPPY) {
                    canvas.drawCircle(x, y, pixel * .55f, ambientPaint);
                } else {
                    canvas.drawRect(x - pixel, y - pixel, x + pixel, y + pixel, ambientPaint);
                }
            } else if (supporterTier) {
                drawSupporterParticle(canvas, star, x, y, angle, size, opacity, color);
            } else if (guitar && star.index % 9 == 0) {
                canvas.save();
                canvas.translate(x, y);
                canvas.rotate((float) Math.toDegrees(star.phase) * .10f);
                canvas.scale(size * 1.5f, size * 1.5f);
                canvas.drawPath(noteGlyph, ambientPaint);
                canvas.restore();
            } else if (star.index % 3 == 0) {
                canvas.drawCircle(x, y, size * .42f, ambientPaint);
            } else {
                canvas.save();
                canvas.translate(x, y);
                canvas.rotate((float) Math.toDegrees(star.phase) * .06f);
                canvas.scale(size, size * 1.16f);
                canvas.drawPath(starGlyph, ambientPaint);
                canvas.restore();
            }
        }
        ambientPaint.setAlpha(255);
    }

    /**
     * The same reusable world-space particle pool, with distinct silver,
     * gold and cut-crystal reflections. Drawn before the opaque model, so
     * moving sparks cannot cover the logo or engraved serial.
     */
    private void drawSupporterParticle(Canvas canvas, SupporterSealGeometry.StarField.Star star,
                                       float x, float y, float angle, float size, float opacity, int base) {
        final boolean diamond = kind == SupporterBadge.Kind.SUPPORTER_DIAMOND;
        final boolean gold = kind == SupporterBadge.Kind.SUPPORTER_GOLD;
        // A smooth travelling glint tied to the same fixed light as the mesh;
        // the independent lifetime pulse keeps it alive at rest and idle turns.
        float nx = .46f * (float) Math.cos(angle), ny = .46f * (float) Math.sin(angle);
        float specular = geometry.normalSpecular(nx, ny, .888f, diamond ? 14f : 8f);
        float pulse = .5f + .5f * (float) Math.sin(star.phase + star.age * 16f + ambientPhase * 6.283185f);
        float glint = Math.min(1f, .13f + .54f * pulse + .33f * specular);
        final int highlight = diamond ? 0xffeefaff : gold ? 0xffffefad : 0xfff7f9ff;
        final int lit = ColorUtils.blendARGB(base, highlight, glint);
        final int alpha = Math.round(255f * opacity * (.70f + .30f * glint));
        ambientPaint.setColor(lit);
        ambientPaint.setAlpha(alpha);
        // Keep ordinary specks compact and let only some larger sparks use a
        // second painted facet. No allocation, blur or unbounded extra pool.
        if (star.index % 4 == 0) {
            canvas.drawCircle(x, y, size * (.30f + .13f * glint), ambientPaint);
            return;
        }
        canvas.save();
        canvas.translate(x, y);
        float spin = (float) Math.toDegrees(star.phase) * .14f + star.age * (star.index % 2 == 0 ? 105f : -105f);
        if (diamond && star.index % 3 == 0) {
            canvas.rotate(spin);
            canvas.scale(size * .72f, size * .72f);
            // Ice-blue facets flash silver or pale lavender without rainbow noise.
            int ice = star.index % 2 == 0 ? 0xff6faee6 : 0xffb5c3f5;
            ambientPaint.setColor(ColorUtils.blendARGB(ice, lit, .44f + .38f * glint));
            ambientPaint.setAlpha(alpha);
            canvas.drawPath(crystalGlyph, ambientPaint);
            ambientPaint.setColor(ColorUtils.blendARGB(lit, highlight, .45f + .44f * glint));
            ambientPaint.setAlpha(Math.round(alpha * (.60f + .40f * glint)));
            canvas.drawPath(crystalFacet, ambientPaint);
        } else if (gold && star.index % 3 == 0) {
            // Warm little flecks stretch in their direction of flight, then fade.
            canvas.rotate((float) Math.toDegrees(angle) + 90f);
            canvas.scale(size * .48f, size * (1.0f + .44f * glint));
            canvas.drawPath(starGlyph, ambientPaint);
        } else {
            canvas.rotate(spin * .45f);
            float scale = size * (.72f + .38f * glint);
            canvas.scale(scale, diamond ? scale * 1.12f : scale);
            canvas.drawPath(starGlyph, ambientPaint);
        }
        canvas.restore();
    }

    private int mixShade(int base, float light) {
        float f = .60f + light * .70f;
        // A little colored reflection in the bevel, not uniform neon glow.
        float shine = light * light;
        return Color.rgb(Math.min(255, Math.round(Color.red(base) * f + shine * (kind == SupporterBadge.Kind.ORBIT ? 8 : 13))),
                Math.min(255, Math.round(Color.green(base) * f + shine * (kind == SupporterBadge.Kind.TREE ? 12 : 7))),
                Math.min(255, Math.round(Color.blue(base) * f + shine * (kind == SupporterBadge.Kind.ORBIT ? 16 : 3))));
    }
}
