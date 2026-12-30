package app.exteraless.badges;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import app.exteraless.appearance.MaterialMotion;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Stars.ProfileGiftOrbit;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

/** Opt-in orbit of verified miniature 3D models. Only a hit on a seal owns a touch stream. */
public final class ProfileSealOrbitView extends ViewGroup {
    private final long peer;
    private final View avatar;
    private final Theme.ResourcesProvider resourcesProvider;
    private final Consumer<SupporterBadge> open;
    private final SealOrbitGeometry geometry = new SealOrbitGeometry();
    private final Paint bubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ProfileGiftOrbit.Body[] bodies = new ProfileGiftOrbit.Body[SealOrbitGeometry.MAX_SEALS];
    private List<SupporterBadge> seals = Collections.emptyList();
    private final BadgesRepository.Listener listener = this::refresh;
    private boolean active, ready;
    private float headerTop, contentBottom, titleTop, reveal;
    private int position;
    private long frame;
    private double seconds;
    private int pointer = -1, held = -1;
    private float downX, downY, offsetX, offsetY;
    private boolean dragging;
    private VelocityTracker velocity;

    public ProfileSealOrbitView(Context context, long peer, View avatar, Theme.ResourcesProvider provider, Consumer<SupporterBadge> open) {
        super(context);
        this.peer = peer;
        this.avatar = avatar;
        this.open = open;
        resourcesProvider = provider;
        setClipChildren(false);
        setClipToPadding(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        for (int i = 0; i < bodies.length; i++) bodies[i] = new ProfileGiftOrbit.Body();
    }

    public boolean hasActiveSealTouch() { return held >= 0; }

    public void setActive(boolean value) {
        if (active == value) return;
        active = value;
        frame = 0;
        if (value) refresh();
        else hideBodies();
        invalidate();
    }

    public void setGeometry(float headerTop, float contentBottom, float titleTop, int position, float reveal) {
        this.headerTop = headerTop;
        this.contentBottom = contentBottom;
        this.titleTop = titleTop;
        this.position = position;
        this.reveal = reveal;
        if (reveal <= 0) hideBodies();
        invalidate();
    }

    private void refresh() {
        List<SupporterBadge> next = BadgesRepository.INSTANCE.orbitSealsOf(peer);
        if (!seals.equals(next)) {
            hideBodies();
            seals = next;
            removeAllViews();
            for (int i = 0; i < Math.min(seals.size(), bodies.length); i++) {
                SupporterBadge badge = seals.get(i);
                bodies[i].placed = false;
                bodies[i].vx = bodies[i].vy = 0;
                // Actual beveled mesh or original Claude miniature frames, with their own
                // rotation clocks and per-kind particles; no flat bitmap substitute.
                SupporterSealView model = new SupporterSealView(getContext(), badge, badge.kind, resourcesProvider, true);
                model.setContinuousShowcase(true);
                model.setVisibility(INVISIBLE);
                addView(model, new LayoutParams(dp(48), dp(48)));
            }
            requestLayout();
        }
        invalidate();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        BadgesRepository.INSTANCE.addListener(listener);
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        BadgesRepository.INSTANCE.removeListener(listener);
        hideBodies();
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) hideBodies();
        else invalidate();
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (!visible) hideBodies();
        else invalidate();
    }

    private void hideBodies() {
        ready = false;
        frame = 0;
        geometry.resetBubbles();
        finishTouch(false, false);
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).setVisibility(INVISIBLE);
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec));
        int size = MeasureSpec.makeMeasureSpec(dp(48), MeasureSpec.EXACTLY);
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(size, size);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (changed) {
            for (ProfileGiftOrbit.Body body : bodies) body.placed = false;
            geometry.resetBubbles();
        }
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            child.layout(0, 0, child.getMeasuredWidth(), child.getMeasuredHeight());
        }
    }

    private boolean canRender() {
        return active && reveal > 0 && !seals.isEmpty() && isAttachedToWindow() && isShown()
                && getWindowVisibility() == VISIBLE && avatar.isShown() && avatar.getAlpha() > 0
                && BadgesRepository.INSTANCE.transferOwnershipReady();
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        if (!canRender()) {
            hideBodies();
            return;
        }
        float width = avatar.getWidth() * avatar.getScaleX();
        float height = avatar.getHeight() * avatar.getScaleY();
        float left = dpf2(12), right = getWidth() - dpf2(12);
        // Use the same broad cover playfield as native NFT gifts. A narrow
        // lane beside a left/right portrait made eight bodies illegibly small.
        float top = headerTop + dpf2(3), bottom = Math.min(contentBottom + dpf2(24), getHeight());
        int count = getChildCount();
        if (Math.min(width, height) < dpf2(56) || !geometry.fit(avatar.getX(), avatar.getY(), width, height,
                left, top, right, bottom, dpf2(24), dpf2(2), count)) {
            hideBodies();
            return;
        }
        ready = true;
        boolean motion = MaterialMotion.enabled();
        long now = SystemClock.uptimeMillis();
        float elapsed = motion && frame != 0 ? Math.min(.032f, Math.max(0, now - frame) / 1000f) : 0f;
        frame = motion ? now : 0;
        if (motion) seconds = (seconds + elapsed) % SealOrbitGeometry.PERIOD_SECONDS;
        geometry.step(bodies, count, held < 0 ? null : bodies[held], seconds, elapsed, motion);
        for (int i = 0; i < count; i++) {
            View model = getChildAt(i);
            ProfileGiftOrbit.Body body = bodies[i];
            // Clamp the whole renderer, including particles, not just its emblem.
            float scale = 2 * body.radius / Math.max(1, model.getWidth());
            model.setTranslationX(body.x - model.getWidth() / 2f);
            model.setTranslationY(body.y - model.getHeight() / 2f);
            model.setScaleX(scale);
            model.setScaleY(scale);
            model.setAlpha(reveal * avatar.getAlpha());
            model.setVisibility(VISIBLE);
        }
        canvas.save();
        canvas.clipRect(left, top, right, bottom);
        // All tinted shells are below the real 3D models and their particles.
        // Never scale the artwork or change its circular hit target.
        for (int i = 0; i < count; i++) {
            drawBubble(canvas, bodies[i], geometry.bubbles[i], seals.get(i).kind,
                    reveal * avatar.getAlpha());
        }
        super.dispatchDraw(canvas);
        canvas.restore();
        if (motion) postInvalidateOnAnimation();
    }

    private static int bubbleColor(SupporterBadge.Kind kind) {
        return switch (kind) {
            case SUPPORTER -> 0xffc68b51;
            case SUPPORTER_SILVER -> 0xffc7ccd5;
            case SUPPORTER_GOLD -> 0xffffcc52;
            case SUPPORTER_DIAMOND -> 0xff76c9fa;
            case TREE -> 0xff45bf6b;
            case ORBIT -> 0xffa38af2;
            case GUITAR_YUI -> 0xffed942e;
            case GUITAR_MIO -> 0xffb98a53;
            case GUITAR_AZUSA -> 0xffb9516d;
            case PIONEER -> 0xffffd78d;
            case CLAUDE_ORANGE -> 0xfffa9d60;
        };
    }

    private void drawBubble(Canvas canvas, ProfileGiftOrbit.Body body, SealOrbitGeometry.Bubble bubble,
                            SupporterBadge.Kind kind, float alpha) {
        // The largest stretched extent, including stroke, stays within the
        // physical body. The shell can squash without pushing through walls.
        float radius = body.radius * .89f;
        float rx = radius * bubble.along(), ry = radius * bubble.across();
        canvas.save();
        canvas.translate(body.x, body.y);
        canvas.rotate(bubble.angle);
        bubblePaint.setColor(bubbleColor(kind));
        bubblePaint.setStyle(Paint.Style.FILL);
        bubblePaint.setAlpha(Math.round(72 * alpha));
        canvas.drawOval(-rx, -ry, rx, ry, bubblePaint);
        bubblePaint.setStyle(Paint.Style.STROKE);
        bubblePaint.setStrokeWidth(Math.min(dpf2(1.25f), body.radius * .055f));
        bubblePaint.setAlpha(Math.round(140 * alpha));
        canvas.drawOval(-rx, -ry, rx, ry, bubblePaint);
        canvas.restore();
    }

    private int hit(float x, float y) {
        if (!ready || !canRender()) return -1;
        for (int i = getChildCount() - 1; i >= 0; i--) {
            ProfileGiftOrbit.Body body = bodies[i];
            if (Math.hypot(x - body.x, y - body.y) <= body.radius) return i;
        }
        return -1;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            finishTouch(false, false);
            int index = hit(event.getX(), event.getY());
            if (index < 0) return false;
            held = index;
            getChildAt(index).setTranslationZ(dp(2));
            pointer = event.getPointerId(0);
            downX = event.getX(); downY = event.getY();
            offsetX = bodies[index].x - downX; offsetY = bodies[index].y - downY;
            velocity = VelocityTracker.obtain();
            velocity.addMovement(event);
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        if (held < 0) return false;
        if (!canRender() || !ready || action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
            finishTouch(false, false);
            return true;
        }
        int index = event.findPointerIndex(pointer);
        if (index < 0) {
            finishTouch(false, false);
            return true;
        }
        velocity.addMovement(event);
        if (action == MotionEvent.ACTION_MOVE) {
            float x = event.getX(index), y = event.getY(index);
            dragging |= Math.hypot(x - downX, y - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if (dragging) {
                ProfileGiftOrbit.Body body = bodies[held];
                body.x = x + offsetX; body.y = y + offsetY;
                velocity.computeCurrentVelocity(1000, dp(1150));
                body.vx = velocity.getXVelocity(pointer); body.vy = velocity.getYVelocity(pointer);
                invalidate();
            }
        } else if (action == MotionEvent.ACTION_UP) {
            finishTouch(true, !dragging);
        }
        return true;
    }

    private void finishTouch(boolean release, boolean click) {
        int old = held;
        held = -1;
        boolean moved = dragging;
        dragging = false;
        if (velocity != null) {
            if (old >= 0 && release && moved && MaterialMotion.enabled()) {
                velocity.computeCurrentVelocity(1000, dp(1150));
                bodies[old].vx = velocity.getXVelocity(pointer);
                bodies[old].vy = velocity.getYVelocity(pointer);
            }
            velocity.recycle(); velocity = null;
        }
        if (pointer >= 0 && getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        pointer = -1;
        if (old >= 0) {
            if (old < getChildCount()) getChildAt(old).setTranslationZ(0);
            if (!release || !MaterialMotion.enabled()) bodies[old].vx = bodies[old].vy = 0;
            if (click && !moved && old < seals.size() && canRender()
                    && BadgesRepository.INSTANCE.orbitSealsOf(peer).contains(seals.get(old))) {
                open.accept(seals.get(old));
            }
            invalidate();
        }
    }
}
