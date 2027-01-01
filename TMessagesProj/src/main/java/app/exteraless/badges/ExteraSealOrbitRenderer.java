package app.exteraless.badges;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import app.exteraless.settingslist.ProfileAvatarShape;
import com.exteragram.messenger.player.rhythm.RhythmTap;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.SharedConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

/**
 * Materialless adapter for the exteraGram 13.5.0 profile drops:
 * https://github.com/exteraSquad/exteraGram/blob/216aa7de4398173b2b7e484e08aba1a81300f521/TMessagesProj/src/main/java/org/telegram/ui/Stars/ProfileGiftsView.java
 *
 * Retains verified materialless 3D seal art, the full hero playfield and local motion policy.
 * The imported glass/star shaders and touch physics use Materialless geometry and live music rhythm.
 */
final class ExteraSealOrbitRenderer {
    private static final float CRUISE = (float) (2 * Math.PI / SealOrbitGeometry.PERIOD_SECONDS), FLOW = .9f, WOBBLE = 1.05f;
    private final ViewGroup host;
    private final View avatar;
    private final ToIntFunction<SupporterBadge.Kind> colors;
    private final Consumer<SupporterBadge> open;
    private ExteraSealOrbitPhysics orbit = new ExteraSealOrbitPhysics();
    private final HashMap<Long, Visual> visuals = new HashMap<>();
    private final ArrayList<Visual> sorted = new ArrayList<>();
    private final float[] ringsExtent = new float[2];
    private final float[] stars = new float[ExteraSealSparkles.COUNT * ExteraSealSparkles.STRIDE];
    private final Paint fallback = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path avatarPath = new Path();
    private final Region avatarRegion = new Region(), clipRegion = new Region();
    private final RhythmTap.State rhythm = new RhythmTap.State();
    private boolean rhythmConsumerActive;
    private float beatEnvelope, avatarPulse, frameTintAmount;
    private int frameTintColor;
    private ProfileAvatarShape.Morph shape;
    private View background;
    private ExteraSealDropShader.Backdrop backBackdrop, frontBackdrop;
    private long[] ids = {};
    private long frame;
    private float time, flow, spinHalfW, spinHalfH, left, top, right, bottom;
    private boolean ready, motion, spinTracking, spinning, holding;
    private int pointer = -1;
    private float downX, downY;
    private VelocityTracker tracker;

    ExteraSealOrbitRenderer(ViewGroup host, View avatar, ToIntFunction<SupporterBadge.Kind> colors,
                            Consumer<SupporterBadge> open) {
        this.host = host;
        this.avatar = avatar;
        this.colors = colors;
        this.open = open;
    }

    void setBackdrop(View background, ProfileAvatarShape.Morph shape) {
        this.background = background;
        this.shape = shape;
    }

    boolean hasActiveTouch() { return holding || spinning; }

    /** Number, kind, date form the verified caption identity; no server or ownership data is written. */
    private static long id(SupporterBadge seal) {
        return ((long) seal.kind.ordinal() << 52) | ((long) seal.number << 22) | (seal.since.toEpochDay() & 0x3fffffL);
    }

    void sync(List<SupporterBadge> seals, boolean motion) {
        long[] next = new long[seals.size()];
        for (int i = 0; i < next.length; i++) next[i] = id(seals.get(i));
        if (Arrays.equals(ids, next)) return;
        // A removed/expired proof must never keep rendering during the upstream leaving spring.
        cancelTouch();
        orbit.setIds(next, motion);
        orbit.satellites.removeIf(s -> !contains(next, s.id));
        visuals.keySet().removeIf(id -> !contains(next, id));
        for (SupporterBadge seal : seals) {
            long key = id(seal);
            if (!visuals.containsKey(key)) visuals.put(key, new Visual(seal, key));
        }
        ids = next;
    }

    private static boolean contains(long[] array, long value) {
        for (long id : array) if (id == value) return true;
        return false;
    }

    float getAvatarPulse() { return avatarPulse; }
    float getFrameTintAmount() { return frameTintAmount; }
    int getFrameTintColor() { return frameTintColor; }

    private void invalidateAvatar() {
        avatar.invalidate();
        if (avatar instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) group.getChildAt(i).invalidate();
        }
        // ProfileActivity paints the pulse in avatarContainer2.drawChild, not in the
        // image alone. Re-record that ancestor too when the shared pulse changes.
        if (avatar.getParent() instanceof View parent) {
            parent.invalidate();
            if (parent.getParent() instanceof View grandparent) grandparent.invalidate();
        }
    }

    private void setRhythmActive(boolean active) {
        if (rhythmConsumerActive == active) return;
        rhythmConsumerActive = active;
        RhythmTap.setOrbitConsumer(host, active);
    }

    void pause() {
        frame = 0;
        ready = false;
        setRhythmActive(false);
        orbit.clearMusic();
        beatEnvelope = 0f;
        if (avatarPulse != 0f || frameTintAmount != 0f) {
            avatarPulse = frameTintAmount = 0f;
            invalidateAvatar();
        }
        cancelTouch();
    }

    void reset() {
        pause();
        ids = new long[0];
        orbit = new ExteraSealOrbitPhysics();
        visuals.clear();
        sorted.clear();
        time = flow = 0f;
        frontBackdrop = backBackdrop = null;
    }

    /**
     * The shared Materialless path and shell size drive the original liquid-drop springs.
     * All seals draw in front of the portrait; the full hero stays draggable.
     */
    void draw(Canvas canvas, SealOrbitGeometry geometry, List<SupporterBadge> seals,
              float actualX, float actualY, float actualW, float actualH, float cardBottom,
              float collapse, float alpha, boolean openHeader, boolean sideAvatar,
              boolean motion, BiConsumer<Canvas, View> drawChild) {
        this.motion = motion;
        ready = openHeader;
        final float density = AndroidUtilities.density;
        left = geometry.left;
        right = geometry.right;
        top = geometry.top;
        bottom = cardBottom;
        float orbitCX = sideAvatar ? (left + right) * .5f : geometry.centerX;
        float orbitCY = geometry.centerY;
        orbit.centerX = orbitCX / density;
        orbit.centerY = orbitCY / density;
        orbit.avatarX = (actualX + actualW * .5f) / density;
        orbit.avatarY = (actualY + actualH * .5f) / density;
        orbit.avatarRadius = actualW / 2f / density;
        orbit.scale = Math.max(.1, geometry.radiusX / 138f / density);
        orbit.setMaterialPath(geometry, density);
        orbit.minX = left / density;
        orbit.minY = top / density;
        orbit.maxX = right / density;
        orbit.maxY = geometry.bottom / density; // the full, expanded card (including music/Gram)
        orbit.setCruise(motion ? CRUISE : 0);
        sync(seals, motion);

        final long now = SystemClock.uptimeMillis();
        double dt = frame == 0 ? 0 : Math.min(Math.max(0, now - frame), 32) / 1000.0;
        frame = now;
        final boolean rhythmActive = motion && ready;
        setRhythmActive(rhythmActive);
        RhythmTap tap = rhythmActive ? RhythmTap.getCurrent() : null;
        rhythm.clearEvents();
        final boolean music = tap != null && tap.readOrbit(host, rhythm);
        beatEnvelope = music ? Math.max(clamp(rhythm.beat), beatEnvelope * (float) Math.exp(-dt / .16)) : 0f;
        final float bass = music ? clamp(rhythm.bass) : 0f;
        orbit.setMusic(music, beatEnvelope, bass, music ? clamp(rhythm.energy) : 0f);
        orbit.step(dt, now / 1000.0, !motion);
        final float nextPulse = rhythmActive ? clamp((float) orbit.throb() + bass / 6f) : 0f;
        final boolean pulseChanged = Math.abs(nextPulse - avatarPulse) > .0001f;
        avatarPulse = nextPulse;
        if (motion && dt > 0) {
            time = (float) ((time + dt) % 3600);
            flow = (float) ((flow + FLOW * dt) % 3600);
        }
        orbit.ringsExtent(ringsExtent);
        spinHalfW = ringsExtent[0] * density;
        spinHalfH = ringsExtent[1] * density;
        avatarPath.rewind();
        if (shape != null) {
            shape.update();
            shape.write(avatarPath, actualX, actualY, actualW, actualH, 0, 0);
        } else {
            avatarPath.addOval(actualX, actualY, actualX + actualW, actualY + actualH, Path.Direction.CW);
        }
        clipRegion.set(0, 0, host.getWidth(), host.getHeight());
        avatarRegion.setPath(avatarPath, clipRegion);

        final float cx = actualX + actualW * .5f, cy = actualY + actualH * .5f;
        sorted.clear();
        for (int i = 0; i < ids.length && i < host.getChildCount(); i++) {
            Visual visual = visuals.get(ids[i]);
            ExteraSealOrbitPhysics.Satellite s = orbit.find(ids[i]);
            if (visual == null || s == null) continue;
            visual.s = s;
            visual.model = host.getChildAt(i);
            if (motion && dt > 0) visual.sparkles.step(dt, s.x - orbit.centerX, s.y - orbit.centerY, s.radius, s.grow);
            float gx = (float) s.x * density, gy = (float) s.y * density, radius = (float) s.radius;
            gx = SealOrbitGeometry.collapseCoordinate(cx, geometry.centerX, gx, collapse);
            gy = SealOrbitGeometry.collapseCoordinate(cy, geometry.centerY, gy, collapse);
            radius *= .35f + .65f * collapse;
            visual.x = gx;
            visual.y = gy;
            visual.radius = radius;
            visual.alpha = alpha * collapse;
            // The shell is .89 of the native physics radius. Undo that ratio
            // for the original 3D model, so its diameter matches Materialless.
            float extent = radius * density * 2f / .89f;
            View model = visual.model;
            model.setTranslationX(gx - model.getWidth() / 2f);
            model.setTranslationY(gy - model.getHeight() / 2f);
            model.setScaleX(extent / Math.max(1, model.getWidth()));
            model.setScaleY(extent / Math.max(1, model.getHeight()));
            model.setRotation(0f);
            model.setAlpha(visual.alpha);
            model.setVisibility(View.VISIBLE);
            sorted.add(visual);
        }
        sorted.sort((a, b) -> Double.compare(a.s.order(), b.s.order()));
        if (updateFrameTint(cx, cy, actualW, actualH, density, collapse, dt, motion) || pulseChanged) invalidateAvatar();
        boolean liquid = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && canvas.isHardwareAccelerated() && SharedConfig.getDevicePerformanceClass() >= SharedConfig.PERFORMANCE_CLASS_HIGH;
        if (liquid && background != null) prepareBackdrops();
        canvas.save();
        canvas.clipRect(left, top, right, bottom);
        // Same surface order as Materialless: glass drops remain in front of the portrait.
        for (Visual v : sorted) {
            if (v.alpha <= 0f || v.radius < .5f) continue;
            canvas.save();
            ExteraSealDropShader shader = liquid ? v.shader() : null;
            if (shader != null) {
                float grow = (float) v.s.grow;
                shader.setStars(stars, v.sparkles.pack(stars, v.radius, time, grow, 0));
                float dim = 0f;
                float wobble = WOBBLE * (1f - .45f * clamp(grow)) * (float) v.s.liquid;
                shader.set(v.radius, 1f / density, time, flow, wobble, dim, (float) v.s.glow,
                        1f + grow, (float) v.s.pullX, (float) v.s.pullY, (float) v.s.squashX, (float) v.s.squashY, v.alpha);
                ExteraSealDropShader.Backdrop backdrop = frontBackdrop;
                if (backdrop != null) shader.drawLens(canvas, backdrop.node, v.x, v.y, v.radius, density, 0);
                drawShader(canvas, v, density, shader.body, shader.bodyReach());
                drawChild.accept(canvas, v.model);
                drawShader(canvas, v, density, shader.front, shader.shapeReach());
            } else {
                // Older/low-performance devices keep the same physics, with an inexpensive glass gradient.
                float radiusPx = v.radius * density;
                canvas.save();
                canvas.translate(v.x, v.y);
                canvas.scale(radiusPx, radiusPx);
                fallback.setShader(v.gradient);
                fallback.setAlpha(Math.round(v.alpha * 255));
                canvas.drawCircle(0, 0, 1f, fallback);
                fallback.setShader(null);
                fallback.setColor(colors.applyAsInt(v.seal.kind));
                fallback.setAlpha(Math.round(v.alpha * 135));
                fallback.setStyle(Paint.Style.STROKE);
                fallback.setStrokeWidth(.04f);
                canvas.drawCircle(0, 0, .98f, fallback);
                fallback.setStyle(Paint.Style.FILL);
                canvas.restore();
                drawChild.accept(canvas, v.model);
            }
            canvas.restore();
        }
        canvas.restore();
        if (motion || orbit.isMoving()) host.postInvalidateOnAnimation();
    }

    private static float clamp(float x) {
        return Float.isFinite(x) ? Math.max(0, Math.min(1, x)) : 0f;
    }
    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    static float frameProximity(float dx, float dy, float halfW, float halfH, float radius, float range) {
        if (halfW <= 0 || halfH <= 0 || radius <= 0 || range <= 0) return 0;
        double distance = Math.hypot(dx, dy);
        double edge = distance < .001 ? Math.min(halfW, halfH) : distance / Math.hypot(dx / halfW, dy / halfH);
        float t = clamp(1f - (float) Math.max(0, Math.abs(distance - edge) - radius) / range);
        return t * t * (3f - 2f * t);
    }

    private boolean updateFrameTint(float cx, float cy, float width, float height, float density,
                                    float collapse, double dt, boolean motion) {
        float red = 0, green = 0, blue = 0, weight = 0, strongest = 0;
        for (Visual v : sorted) {
            float closeness = frameProximity(v.x - cx, v.y - cy, width / 2f, height / 2f,
                    v.radius * density, 30f * density) * v.alpha;
            if (closeness <= 0) continue;
            int color = colors.applyAsInt(v.seal.kind);
            red += Color.red(color) * closeness;
            green += Color.green(color) * closeness;
            blue += Color.blue(color) * closeness;
            weight += closeness;
            strongest = Math.max(strongest, closeness);
        }
        float previous = frameTintAmount;
        int oldColor = frameTintColor;
        float k = motion ? (float) (1 - Math.exp(-dt / .10)) : 1f;
        if (weight > 0) {
            int target = Color.rgb(Math.round(red / weight), Math.round(green / weight), Math.round(blue / weight));
            frameTintColor = previous <= .001f ? target : Color.rgb(
                    Math.round(lerp(Color.red(oldColor), Color.red(target), k)),
                    Math.round(lerp(Color.green(oldColor), Color.green(target), k)),
                    Math.round(lerp(Color.blue(oldColor), Color.blue(target), k)));
        }
        frameTintAmount = clamp(lerp(previous, strongest * collapse, k));
        if (frameTintAmount < .001f) frameTintAmount = 0f;
        return Math.abs(frameTintAmount - previous) > .0001f || (frameTintAmount > 0f && frameTintColor != oldColor);
    }

    private static void drawShader(Canvas canvas, Visual v, float density, Paint paint, float radius) {
        canvas.save();
        canvas.translate(v.x, v.y);
        canvas.scale(density, density);
        canvas.drawCircle(0, 0, radius, paint);
        canvas.restore();
    }

    private void prepareBackdrops() {
        if (host.getWidth() <= 0 || bottom <= 0) return;
        if (backBackdrop == null) backBackdrop = new ExteraSealDropShader.Backdrop();
        if (frontBackdrop == null) frontBackdrop = new ExteraSealDropShader.Backdrop();
        final int h = Math.min(host.getHeight(), (int) Math.ceil(bottom));
        if (h <= 0) return;
        Canvas c = backBackdrop.begin(host.getWidth(), h);
        c.save();
        c.translate(background.getLeft(), background.getTop());
        c.concat(background.getMatrix());
        background.draw(c);
        c.restore();
        backBackdrop.end();
        c = frontBackdrop.begin(host.getWidth(), h);
        c.drawRenderNode(backBackdrop.node);
        c.save();
        c.translate(avatar.getLeft(), avatar.getTop());
        c.concat(avatar.getMatrix());
        avatar.draw(c);
        c.restore();
        frontBackdrop.end();
    }

    private Visual hit(float x, float y) {
        if (!ready || x < left || x > right || y < top || y > bottom) return null;
        for (int i = sorted.size() - 1; i >= 0; i--) {
            Visual v = sorted.get(i);
            if (v.s.presence <= .5 || v.alpha <= 0) continue;
            if (Math.hypot(x - v.x, y - v.y) < v.radius * AndroidUtilities.density * 1.1f) return v;
        }
        return null;
    }

    boolean inSpinArea(float x, float y) {
        if (!ready || x < left || x > right || y < top || y > bottom) return false;
        if (hit(x, y) != null) return true; // a thrown seal stays tappable across the whole card
        return Math.abs(x - orbit.centerX * AndroidUtilities.density) <= spinHalfW
                && Math.abs(y - orbit.centerY * AndroidUtilities.density) <= spinHalfH
                && x >= AndroidUtilities.dp(24)
                    && x <= host.getWidth() - AndroidUtilities.dp(24)
                    && !avatarRegion.contains((int) x, (int) y);
    }

    /** Direct seal touches retain the original card's normal hit-testing. Empty space is observed separately. */
    boolean touch(MotionEvent e) {
        final int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            Visual v = hit(e.getX(), e.getY());
            if (v == null) return false;
            cancelTouch();
            begin(e, e.getX(), e.getY());
            orbit.grab(v.s, SystemClock.uptimeMillis() / 1000.0);
            holding = true;
            host.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            intercept(true);
            host.invalidate();
            return true;
        }
        if (!holding) return false;
        final int index = e.findPointerIndex(pointer);
        if (!ready || index < 0 || action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
            cancelTouch();
            return true;
        }
        tracker.addMovement(e);
        float x = e.getX(index), y = e.getY(index);
        if (action == MotionEvent.ACTION_MOVE) drag(x, y);
        else if (action == MotionEvent.ACTION_UP) end(x, y);
        return true;
    }

    /** Native exteraGram horizontal spin on unoccupied ring space; never steal vertical scrolling or avatar long-press. */
    boolean spin(MotionEvent e, float x, float y) {
        if (holding) return false; // the child already owns this stream
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancelTouch();
                if (motion && inSpinArea(x, y) && hit(x, y) == null) {
                    begin(e, x, y);
                    spinTracking = true;
                }
                return false;
            case MotionEvent.ACTION_MOVE:
                if (!spinTracking && !spinning) return false;
                if (!ready || e.findPointerIndex(pointer) < 0) {
                    boolean claimed = spinning;
                    cancelTouch();
                    return claimed;
                }
                tracker.addMovement(e);
                if (spinTracking) {
                    float dx = x - downX, dy = y - downY;
                    int slop = ViewConfiguration.get(host.getContext()).getScaledTouchSlop();
                    if (Math.abs(dx) > slop && Math.abs(dx) > 1.2f * Math.abs(dy)) {
                        spinTracking = false;
                        spinning = true;
                        orbit.startSpin();
                        intercept(true);
                    } else {
                        if (Math.abs(dy) > slop) cancelTouch();
                        return false;
                    }
                }
                drag(x, y);
                return true;
            case MotionEvent.ACTION_UP:
                if (spinning) {
                    tracker.addMovement(e);
                    end(x, y);
                    return true;
                }
                if (spinTracking) cancelTouch();
                return false;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_DOWN:
                final boolean claimed = spinning;
                if (spinTracking || spinning) cancelTouch();
                return claimed;
            default:
                return spinning;
        }
    }

    private void begin(MotionEvent e, float x, float y) {
        pointer = e.getPointerId(0);
        downX = x;
        downY = y;
        tracker = VelocityTracker.obtain();
        tracker.addMovement(e);
    }

    private void drag(float x, float y) {
        orbit.drag((x - downX) / AndroidUtilities.density, (y - downY) / AndroidUtilities.density);
        host.invalidate();
    }

    private void end(float x, float y) {
        final ExteraSealOrbitPhysics.Satellite held = orbit.holding();
        final float density = AndroidUtilities.density;
        tracker.computeCurrentVelocity(1000);
        int result = orbit.release((x - downX) / density, (y - downY) / density,
                tracker.getXVelocity(pointer) / density, tracker.getYVelocity(pointer) / density,
                SystemClock.uptimeMillis() / 1000.0, !motion);
        clearTouch();
        host.invalidate();
        if (result == ExteraSealOrbitPhysics.EVENT_TAPPED && held != null) {
            Visual v = visuals.get(held.id);
            if (v != null) open.accept(v.seal);
        }
    }

    private void intercept(boolean disallow) {
        if (host.getParent() != null) host.getParent().requestDisallowInterceptTouchEvent(disallow);
    }

    void cancelTouch() {
        if (orbit.hasTouch()) orbit.cancelTouch();
        clearTouch();
    }

    private void clearTouch() {
        if (holding || spinning) intercept(false);
        holding = spinning = spinTracking = false;
        pointer = -1;
        if (tracker != null) {
            tracker.recycle();
            tracker = null;
        }
    }

    private final class Visual {
        final SupporterBadge seal;
        final ExteraSealSparkles sparkles;
        final RadialGradient gradient;
        ExteraSealOrbitPhysics.Satellite s;
        View model;
        float x, y, radius, alpha;
        private ExteraSealDropShader shader;
        private boolean triedShader;
        Visual(SupporterBadge seal, long id) {
            this.seal = seal;
            sparkles = new ExteraSealSparkles(id);
            int color = colors.applyAsInt(seal.kind);
            gradient = new RadialGradient(-.2f, -.3f, 1.2f, new int[] {
                    0x65ffffff, 0x44000000 | (color & 0xffffff), 0x65000000 | (color & 0xffffff), color & 0xffffff
            }, new float[] {0, .42f, .8f, 1f}, Shader.TileMode.CLAMP);
        }
        ExteraSealDropShader shader() {
            if (!triedShader) {
                triedShader = true;
                shader = ExteraSealDropShader.create(colors.applyAsInt(seal.kind));
                if (shader != null) shader.setIcon(atlas(host.getContext(), seal.kind));
            }
            return shader;
        }
    }

    /** The same 64/32/16px silhouette atlas used by the original snow-globe shader. */
    private static Bitmap atlas(Context context, SupporterBadge.Kind kind) {
        Bitmap source = SupporterSealDrawable.artwork(context, kind);
        Bitmap atlas = Bitmap.createBitmap(118, 64, Bitmap.Config.ARGB_8888);
        if (source == null) return atlas;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        paint.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
        Canvas c = new Canvas(atlas);
        for (int i = 0; i < 3; i++) {
            int side = 64 >> i, x = i == 0 ? 0 : i == 1 ? 66 : 100;
            c.drawBitmap(source, null, new RectF(x, 0, x + side, side), paint);
        }
        return atlas;
    }
}
