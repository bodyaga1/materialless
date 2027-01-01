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
import app.exteraless.features.BuiltInFeatures;
import app.exteraless.settingslist.ProfileAvatarShape;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Stars.ProfileGiftOrbit;

import java.util.ArrayList;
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
    private final AnimatedFloat[] press = new AnimatedFloat[SealOrbitGeometry.MAX_SEALS];
    private List<SupporterBadge> seals = Collections.emptyList();
    private final BadgesRepository.Listener listener = this::refresh;
    private boolean active, ready, photoTransition, sideAvatar;
    private float cardBottom, expandedCardBottom;
    private float headerTop, expandedBottom, expandedX, expandedY, expandedSize, reveal, photoAlpha = 1f;
    private long frame;
    private double seconds;
    private float entryElapsed;
    private int pointer = -1, held = -1;
    private float downX, downY, offsetX, offsetY;
    private boolean dragging;
    private boolean exteraMode;
    private final ExteraSealOrbitRenderer extera;
    private VelocityTracker velocity;

    public ProfileSealOrbitView(Context context, long peer, View avatar, Theme.ResourcesProvider provider, Consumer<SupporterBadge> open) {
        super(context);
        this.peer = peer;
        this.avatar = avatar;
        this.open = open;
        resourcesProvider = provider;
        extera = new ExteraSealOrbitRenderer(this, avatar, ProfileSealOrbitView::bubbleColor,
                badge -> {
                    if (canRender() && BadgesRepository.INSTANCE.orbitSealsOf(peer).contains(badge)) open.accept(badge);
                });
        setClipChildren(false);
        setClipToPadding(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        for (int i = 0; i < bodies.length; i++) {
            bodies[i] = new ProfileGiftOrbit.Body();
            press[i] = new AnimatedFloat(0f, this);
        }
    }

    public boolean hasActiveSealTouch() { return held >= 0 || extera.hasActiveTouch(); }

    public float getAvatarPulse() { return exteraMode ? extera.getAvatarPulse() : 0f; }
    public app.exteraless.settingslist.AvatarFrameStyle.Lighting getFrameLighting() {
        return exteraMode ? extera.getFrameLighting() : null;
    }

    public void setExteraBackdrop(View background, ProfileAvatarShape.Morph shape) {
        extera.setBackdrop(background, shape);
    }

    private boolean updateOrbitMode() {
        boolean next = BuiltInFeatures.exteraSealOrbit();
        if (next != exteraMode) {
            finishTouch(false, false);
            extera.reset();
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).setRotation(0f);
                bodies[i].placed = false;
                press[i].force(0f);
            }
            exteraMode = next;
            entryElapsed = 0;
            frame = 0;
            ready = false;
        }
        return exteraMode;
    }

    public boolean isExteraSpinArea(float x, float y) {
        return updateOrbitMode() && ready && canRender() && extera.inSpinArea(x, y);
    }

    public boolean onExteraSpinTouch(MotionEvent event, float x, float y) {
        boolean wasSpinning = extera.hasActiveTouch();
        if (!updateOrbitMode()) return wasSpinning && event.getActionMasked() != MotionEvent.ACTION_DOWN;
        refreshExpiredOwnership();
        if (wasSpinning && !extera.hasActiveTouch() && event.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
        return extera.spin(event, x, y);
    }

    public void cancelExteraGesture() { extera.cancelTouch(); }

    public void setActive(boolean value) {
        if (active == value) return;
        active = value;
        frame = 0;
        if (value) refresh();
        else hideBodies();
        invalidate();
    }

    public void setGeometry(float headerTop, float expandedBottom,
                            float expandedX, float expandedY, float expandedSize, float reveal,
                            float photoAlpha, boolean photoTransition, boolean sideAvatar,
                            float cardBottom, float expandedCardBottom) {
        this.sideAvatar = sideAvatar;
        this.cardBottom = cardBottom;
        this.expandedCardBottom = expandedCardBottom;
        this.headerTop = headerTop;
        this.expandedBottom = expandedBottom;
        this.expandedX = expandedX;
        this.expandedY = expandedY;
        this.expandedSize = expandedSize;
        this.reveal = reveal;
        this.photoAlpha = photoAlpha;
        this.photoTransition = photoTransition;
        if (SealOrbitGeometry.collapseProgress(reveal) <= 0 || photoAlpha <= 0f) hideBodiesForCollapse();
        else if (reveal < 1f || photoTransition) {
            ready = false;
            finishTouch(false, false);
            extera.cancelTouch();
        }
        invalidate();
    }

    private void refresh() {
        List<SupporterBadge> next = BadgesRepository.INSTANCE.orbitSealsOf(peer);
        if (!seals.equals(next)) {
            extera.cancelTouch();
            // Proof expiry may remove only transferable seals. Keep the
            // confirmed survivors in their existing positions and animation.
            ArrayList<SupporterBadge> survivors = new ArrayList<>(seals);
            survivors.retainAll(next);
            if (!next.isEmpty() && survivors.equals(next)) {
                finishTouch(false, false);
                for (int i = seals.size() - 1; i >= 0; i--) {
                    if (next.contains(seals.get(i))) continue;
                    removeViewAt(i);
                    System.arraycopy(bodies, i + 1, bodies, i, bodies.length - i - 1);
                    System.arraycopy(press, i + 1, press, i, press.length - i - 1);
                    System.arraycopy(geometry.bubbles, i + 1, geometry.bubbles, i, geometry.bubbles.length - i - 1);
                    bodies[bodies.length - 1] = new ProfileGiftOrbit.Body();
                    press[press.length - 1] = new AnimatedFloat(0f, this);
                    geometry.bubbles[geometry.bubbles.length - 1] = new SealOrbitGeometry.Bubble();
                }
                seals = next;
                requestLayout();
                invalidate();
                return;
            }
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
        entryElapsed = 0;
        hideBodiesForCollapse();
    }

    private void hideBodiesForCollapse() {
        ready = false;
        frame = 0;
        geometry.resetBubbles();
        finishTouch(false, false);
        if (extera != null) extera.pause();
        for (int i = 0; i < getChildCount(); i++) {
            press[i].force(0f);
            getChildAt(i).setVisibility(INVISIBLE);
        }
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

    private boolean hasRenderableSeals() {
        return active && !seals.isEmpty() && isAttachedToWindow() && isShown()
                && getWindowVisibility() == VISIBLE;
    }

    /** Recheck a cached transferable selection before using it, even before
     * the ledger's expiry notification has reached the listener. */
    private void refreshExpiredOwnership() {
        for (SupporterBadge seal : seals) {
            if (SealTransferProof.transferable(seal) && !BadgesRepository.INSTANCE.transferOwnershipReady()) {
                refresh(); // repository is authoritative; never locally infer any ownership
                return;
            }
        }
    }

    private boolean canRender() {
        return hasRenderableSeals() && SealOrbitGeometry.collapseProgress(reveal) > 0 && photoAlpha > 0f
                && avatar.isShown() && avatar.getAlpha() > 0;
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        refreshExpiredOwnership();
        boolean useExtera = updateOrbitMode();
        if (!hasRenderableSeals()) {
            hideBodies();
            return;
        }
        if (!canRender()) {
            hideBodiesForCollapse();
            return;
        }
        float width = avatar.getWidth() * avatar.getScaleX();
        float height = avatar.getHeight() * avatar.getScaleY();
        float left = dpf2(12), right = getWidth() - dpf2(12);
        // Use the same broad cover playfield as native NFT gifts. A narrow
        // lane beside a left/right portrait made eight bodies illegibly small.
        float top = headerTop + dpf2(3), bottom = Math.min(cardBottom, getHeight());
        int count = getChildCount();
        // Keep the solver in the open cover's space. Shrinking the playfield
        // while scrolling used to make fit() fail and instantly hide all seals.
        // The large gallery photo is not the orbit's portrait. Keep the
        // normal cover geometry while fading, or its growing bounds shift the
        // spring targets and make the ornaments jump/move with the gallery.
        boolean useLiveAvatar = reveal >= 1f && !photoTransition;
        float fitX = useLiveAvatar ? avatar.getX() : expandedX;
        float fitY = useLiveAvatar ? avatar.getY() : expandedY;
        float fitW = useLiveAvatar ? width : expandedSize;
        float fitH = useLiveAvatar ? height : expandedSize;
        if (bottom <= top || !geometry.fit(fitX, fitY, fitW, fitH, left, top, right,
                Math.min(expandedBottom + dpf2(24), getHeight()), dpf2(24), dpf2(2), count)) {
            hideBodies();
            return;
        }
        geometry.setPlayfield(Math.min(expandedCardBottom, getHeight()), sideAvatar,
                headerTop + dpf2(12), expandedBottom, dpf2(2));
        float cx = photoTransition ? geometry.centerX : avatar.getX() + width * .5f;
        float cy = photoTransition ? geometry.centerY : avatar.getY() + height * .5f;
        boolean motion = MaterialMotion.enabled();
        long now = SystemClock.uptimeMillis();
        float elapsed = motion && frame != 0 ? Math.min(.032f, Math.max(0, now - frame) / 1000f) : 0f;
        frame = motion ? now : 0;
        if (motion) seconds = (seconds + elapsed) % SealOrbitGeometry.PERIOD_SECONDS;
        entryElapsed = motion ? Math.min(.36f, entryElapsed + elapsed) : .36f;
        float entry = SealOrbitGeometry.entryProgress(entryElapsed);
        float collapse = SealOrbitGeometry.collapseProgress(reveal) * entry;
        ready = reveal >= 1f && entry >= 1f && !photoTransition;
        float radiusScale = .35f + .65f * collapse;
        float alpha = collapse * avatar.getAlpha() * photoAlpha;
        if (useExtera) {
            extera.draw(canvas, geometry, seals, avatar.getX(), avatar.getY(), width, height,
                    bottom, collapse, avatar.getAlpha() * photoAlpha, ready, sideAvatar,
                    motion, (c, model) -> drawChild(c, model, getDrawingTime()));
            return;
        }
        geometry.step(bodies, count, held < 0 ? null : bodies[held], seconds, elapsed, motion);
        for (int i = 0; i < count; i++) {
            View model = getChildAt(i);
            ProfileGiftOrbit.Body body = bodies[i];
            // Clamp the whole renderer, including particles, not just its emblem.
            // The native NFT gifts grow by 30% on a finger-down. Keep that
            // visual response independent of the shared collision solver.
            float scale = 2 * body.radius * radiusScale * (1f + .30f * press[i].set(i == held, !motion || !ready))
                    / Math.max(1, model.getWidth());
            model.setTranslationX(SealOrbitGeometry.collapseCoordinate(cx, geometry.centerX, body.x, collapse) - model.getWidth() / 2f);
            model.setTranslationY(SealOrbitGeometry.collapseCoordinate(cy, geometry.centerY, body.y, collapse) - model.getHeight() / 2f);
            model.setScaleX(scale);
            model.setScaleY(scale);
            model.setAlpha(alpha);
            model.setVisibility(VISIBLE);
        }
        canvas.save();
        canvas.clipRect(left, top, right, bottom);
        // All tinted shells are below the real 3D models and their particles.
        // The shell and renderer scale together; physical radius is unchanged.
        for (int i = 0; i < count; i++) {
            ProfileGiftOrbit.Body body = bodies[i];
            drawBubble(canvas, body, geometry.bubbles[i], seals.get(i).kind, alpha,
                    SealOrbitGeometry.collapseCoordinate(cx, geometry.centerX, body.x, collapse),
                    SealOrbitGeometry.collapseCoordinate(cy, geometry.centerY, body.y, collapse),
                    getChildAt(i).getScaleX() * getChildAt(i).getWidth() / (2 * body.radius));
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
            case END_CRYSTAL -> 0xffda9dff;
            case TOTEM -> 0xfff7d66b;
            case SKIPPY -> 0xffffd968;
            case GOLDEN_APPLE -> 0xffffc848;
        };
    }

    private void drawBubble(Canvas canvas, ProfileGiftOrbit.Body body, SealOrbitGeometry.Bubble bubble,
                            SupporterBadge.Kind kind, float alpha, float x, float y, float scale) {
        // The largest stretched extent, including stroke, stays within the
        // physical body. The shell can squash without pushing through walls.
        float radius = body.radius * .89f;
        float rx = radius * bubble.along(), ry = radius * bubble.across();
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(scale, scale);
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
        if (!ready || !canRender()
                || x < dpf2(12) || x > getWidth() - dpf2(12)
                || y < headerTop + dpf2(3) || y > Math.min(cardBottom, getHeight())) return -1;
        for (int i = getChildCount() - 1; i >= 0; i--) {
            ProfileGiftOrbit.Body body = bodies[i];
            View model = getChildAt(i);
            float radius = model.getWidth() * model.getScaleX() * .5f;
            if (body.placed && Math.hypot(x - body.x, y - body.y) <= radius) return i;
        }
        return -1;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        // If a proof expired during a gesture, release the cached touch safely.
        boolean hadTouch = held >= 0;
        boolean hadExteraTouch = extera.hasActiveTouch();
        refreshExpiredOwnership();
        if (hadTouch && held < 0 && event.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
        if (hadExteraTouch && !extera.hasActiveTouch() && event.getActionMasked() != MotionEvent.ACTION_DOWN) return true;
        if (updateOrbitMode()) return extera.touch(event);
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
            bodies[index].vx = bodies[index].vy = 0;
            velocity = VelocityTracker.obtain();
            velocity.addMovement(event);
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            invalidate();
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
