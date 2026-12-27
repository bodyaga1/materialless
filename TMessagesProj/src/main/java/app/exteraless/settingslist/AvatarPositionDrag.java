package app.exteraless.settingslist;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;

import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.IntToDoubleFunction;
import java.util.function.Predicate;

import org.telegram.messenger.AndroidUtilities;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.appearance.MaterialMotion;
import app.exteraless.appearance.TapFeedback;
import tw.nekomimi.nekogram.NekoConfig;

/** A long press claims the portrait gesture; ordinary taps and swipes stay with the host. */
public final class AvatarPositionDrag {
    private static final int NO_POSITION = -1;
    private final View avatar;
    private final ViewGroup header;
    private final BooleanSupplier canDrag;
    private final IntSupplier currentPosition;
    private final IntToDoubleFunction targetCenterX;
    private final IntConsumer commit;
    private final int touchSlop;
    private final int[] headerLocation = new int[2];
    private final RectF avatarBounds = new RectF();
    private final float[] targets = new float[3];
    private final float[] translationVector = new float[2];
    private final Runnable longPress = this::beginDrag;
    private MotionEvent down;
    private Predicate<MotionEvent> cancelOriginalTouch;
    private Targets overlay;
    private SpringAnimation spring;
    private float baseTranslation;
    private float originalCenter;
    private int highlighted;
    private int accepted = NO_POSITION;
    private boolean dragging;
    private boolean consumesStream;
    private Runnable onDragFrame;

    /** Positions and target center coordinates are physical left (0), center (1), right (2). */
    public AvatarPositionDrag(View avatar, ViewGroup header, BooleanSupplier canDrag,
            IntSupplier currentPosition, IntToDoubleFunction targetCenterX, IntConsumer commit) {
        this.avatar = avatar;
        this.header = header;
        this.canDrag = canDrag;
        this.currentPosition = currentPosition;
        this.targetCenterX = targetCenterX;
        this.commit = commit;
        touchSlop = ViewConfiguration.get(avatar.getContext()).getScaledTouchSlop();
        avatar.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {}
            @Override public void onViewDetachedFromWindow(View view) { cancel(); }
        });
        header.addOnLayoutChangeListener((view, left, top, right, bottom,
                oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft) cancel();
        });
    }

    /** For an avatar handling its own taps. The avatar must not have a different touch listener. */
    public static AvatarPositionDrag attach(View avatar, ViewGroup header, BooleanSupplier canDrag,
            IntSupplier currentPosition, IntToDoubleFunction targetCenterX, IntConsumer commit) {
        AvatarPositionDrag drag = new AvatarPositionDrag(avatar, header, canDrag,
                currentPosition, targetCenterX, commit);
        Predicate<MotionEvent> normalTouch = avatar::onTouchEvent;
        avatar.setOnTouchListener((view, event) -> drag.handle(event, normalTouch, false));
        return drag;
    }

    /** Invalidate separately drawn decorations whose bounds depend on the portrait. */
    public void setOnDragFrame(Runnable callback) {
        onDragFrame = callback;
    }

    /** For hosts with separate layers handling avatar touches (e.g. the Stories ring). */
    public boolean dispatchTouchEvent(MotionEvent event, Predicate<MotionEvent> normalDispatch) {
        if (handle(event, normalDispatch, true)) return true;
        boolean consumed = normalDispatch.test(event);
        if (!consumed && event.getActionMasked() == MotionEvent.ACTION_DOWN) clearDown();
        return consumed;
    }

    /** True while this helper owns the portrait's horizontal translation. */
    public boolean isDragging() {
        return dragging || spring != null;
    }

    /** Cancel a pending/active drag. An already released selection is still applied. */
    public void cancel() {
        clearDown();
        if (isDragging()) finishDrag();
    }

    private boolean handle(MotionEvent event, Predicate<MotionEvent> normalDispatch, boolean hitTest) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancel();
                consumesStream = false;
                if (ready() && (!hitTest || hitAvatar(event))) {
                    down = MotionEvent.obtain(event);
                    cancelOriginalTouch = normalDispatch;
                    avatar.getHandler().postAtTime(longPress, event.getDownTime() + ViewConfiguration.getLongPressTimeout());
                }
                return false;
            case MotionEvent.ACTION_MOVE:
                if (!consumesStream) {
                    if (down != null && (Math.abs(event.getRawX() - down.getRawX()) > touchSlop
                            || Math.abs(event.getRawY() - down.getRawY()) > touchSlop)) clearDown();
                    return false;
                }
                if (dragging) {
                    if (event.getPointerCount() != 1 || !ready()) cancel();
                    else updateDrag(event.getRawX());
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging && ready()) {
                    updateDrag(event.getRawX());
                    releaseDrag();
                    consumesStream = false;
                    return true;
                }
                // No native click after the helper sent ACTION_CANCEL at activation.
                boolean consumed = consumesStream;
                consumesStream = false;
                cancel();
                return consumed;
            case MotionEvent.ACTION_POINTER_DOWN:
                cancel();
                return consumesStream;
            case MotionEvent.ACTION_CANCEL:
                boolean wasConsuming = consumesStream;
                consumesStream = false;
                cancel();
                return wasConsuming;
            default:
                return consumesStream;
        }
    }

    private boolean ready() {
        return avatar.isAttachedToWindow() && avatar.isShown() && avatar.isEnabled()
                && header.getWidth() > 0 && canDrag.getAsBoolean();
    }

    private boolean hitAvatar(MotionEvent event) {
        if (!readAvatarBounds()) return false;
        header.getLocationOnScreen(headerLocation);
        float x = (event.getRawX() - headerLocation[0] - avatarBounds.centerX()) / (avatarBounds.width() / 2f);
        float y = (event.getRawY() - headerLocation[1] - avatarBounds.centerY()) / (avatarBounds.height() / 2f);
        return x * x + y * y <= 1f;
    }

    private void beginDrag() {
        if (down == null || !ready() || !readAvatarBounds()) {
            clearDown();
            return;
        }
        float width = header.getWidth();
        float inset = Math.min(width / 3f, avatarBounds.width() / 2f + dp(16));
        for (int i = 0; i < targets.length; i++) {
            float x = targetCenterX == null ? (i == 0 ? inset : i == 1 ? width / 2f : width - inset)
                    : (float) targetCenterX.applyAsDouble(i);
            if (Float.isNaN(x) || x < 0 || x > width || (i > 0 && x <= targets[i - 1])) {
                clearDown();
                return;
            }
            targets[i] = x;
        }
        translationVector[0] = 1f;
        translationVector[1] = 0f;
        for (ViewParent p = avatar.getParent(); p instanceof View && p != header; p = p.getParent()) {
            ((View) p).getMatrix().mapVectors(translationVector);
        }
        if (translationVector[0] <= .01f) {
            clearDown();
            return;
        }
        // Claim before a child can perform its own long click. It still received the normal DOWN.
        final MotionEvent cancel = MotionEvent.obtain(down);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        consumesStream = true;
        try {
            cancelOriginalTouch.test(cancel);
        } finally {
            cancel.recycle();
        }
        if (down == null || !ready() || !readAvatarBounds()) {
            clearDown();
            return;
        }
        baseTranslation = avatar.getTranslationX();
        originalCenter = avatarBounds.centerX();
        highlighted = Math.max(0, Math.min(2, currentPosition.getAsInt()));
        dragging = true;
        disallowIntercept(true);
        overlay = new Targets();
        overlay.setBounds(0, 0, header.getWidth(), header.getHeight());
        header.getOverlay().add(overlay);
        if (!NekoConfig.disableVibration.Bool()) avatar.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    private boolean readAvatarBounds() {
        avatarBounds.set(0f, 0f, avatar.getWidth(), avatar.getHeight());
        for (View view = avatar; view != header; ) {
            if (!(view.getParent() instanceof View parent)) return false;
            view.getMatrix().mapRect(avatarBounds);
            avatarBounds.offset(view.getLeft() - parent.getScrollX(), view.getTop() - parent.getScrollY());
            view = parent;
        }
        return !avatarBounds.isEmpty();
    }

    static int nearestPosition(float center, float[] anchors, int current) {
        int nearest = current;
        for (int i = 0; i < anchors.length; i++) {
            if (Math.abs(center - anchors[i]) < Math.abs(center - anchors[nearest])) nearest = i;
        }
        return nearest;
    }

    private void updateDrag(float rawX) {
        float delta = rawX - down.getRawX();
        if (delta == 0f && avatar.getTranslationX() == baseTranslation) return;
        float center = Math.max(targets[0], Math.min(targets[2], originalCenter + delta));
        avatar.setTranslationX(baseTranslation + (center - originalCenter) / translationVector[0]);
        final int nearest = nearestPosition(center, targets, highlighted);
        if (nearest != highlighted) {
            highlighted = nearest;
            TapFeedback.perform(avatar);
        }
        redraw();
    }

    private void releaseDrag() {
        clearDown();
        dragging = false;
        disallowIntercept(false);
        int current = currentPosition.getAsInt();
        accepted = current == highlighted ? NO_POSITION : highlighted;
        float end = accepted == NO_POSITION ? baseTranslation
                : baseTranslation + (targets[accepted] - originalCenter) / translationVector[0];
        if (!MaterialMotion.enabled() || Math.abs(end - avatar.getTranslationX()) < 1f) {
            finishDrag();
            return;
        }
        spring = new SpringAnimation(avatar, SpringAnimation.TRANSLATION_X, end);
        spring.getSpring().setDampingRatio(.76f).setStiffness(SpringForce.STIFFNESS_MEDIUM);
        spring.addUpdateListener((animation, value, velocity) -> redraw());
        spring.addEndListener((animation, canceled, value, velocity) -> {
            if (spring == animation) finishDrag();
        });
        spring.start();
    }

    private void finishDrag() {
        dragging = false;
        final SpringAnimation running = spring;
        spring = null;
        if (running != null) running.cancel();
        disallowIntercept(false);
        if (overlay != null) {
            header.getOverlay().remove(overlay);
            overlay = null;
        }
        avatar.setTranslationX(baseTranslation);
        redraw();
        final int position = accepted;
        accepted = NO_POSITION;
        if (position != NO_POSITION) commit.accept(position);
    }

    private void disallowIntercept(boolean disallow) {
        ViewParent parent = avatar.getParent();
        if (parent != null) parent.requestDisallowInterceptTouchEvent(disallow);
    }

    private void clearDown() {
        avatar.removeCallbacks(longPress);
        if (down != null) {
            down.recycle();
            down = null;
        }
        cancelOriginalTouch = null;
    }

    private void redraw() {
        if (overlay != null) overlay.invalidateSelf();
        header.postInvalidateOnAnimation();
        if (onDragFrame != null) onDragFrame.run();
    }

    private final class Targets extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path portrait = new Path();
        private final DashPathEffect dash = new DashPathEffect(new float[]{dp(3), dp(4)}, 0f);
        private final ExpressiveStyle style = new ExpressiveStyle(null);
        private final int accent = style.primary & 0x00ffffff;
        private final String hint = FloatingDockConfig.tr("Перетащи аватарку", "Drag avatar");

        @Override public void draw(Canvas canvas) {
            if (!readAvatarBounds()) return;
            int save = canvas.save();
            portrait.rewind();
            portrait.addOval(avatarBounds, Path.Direction.CW);
            if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(portrait);
            else canvas.clipPath(portrait, Region.Op.DIFFERENCE);
            final float spacing = Math.min(targets[1] - targets[0], targets[2] - targets[1]);
            final float radius = Math.max(1f, Math.min(avatarBounds.width() / 2f + dp(4), spacing / 2f - dp(3)));
            for (int i = 0; i < targets.length; i++) {
                final boolean active = i == highlighted;
                paint.setStyle(Paint.Style.FILL);
                paint.setPathEffect(null);
                paint.setColor(accent | (active ? 0x44000000 : 0x1c000000));
                canvas.drawCircle(targets[i], avatarBounds.centerY(), radius, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(active ? 2 : 1));
                paint.setPathEffect(active ? null : dash);
                paint.setColor(accent | (active ? 0xff000000 : 0x99000000));
                canvas.drawCircle(targets[i], avatarBounds.centerY(), radius, paint);
            }
            canvas.restoreToCount(save);
            drawHint(canvas, radius);
        }

        private void drawHint(Canvas canvas, float radius) {
            float w = header.getWidth();
            float h = dp(26);
            float gap = dp(7);
            float extent = Math.max(avatarBounds.height() / 2f, radius);
            float top = avatarBounds.centerY() - extent - gap - h;
            if (top < dp(8)) top = avatarBounds.centerY() + extent + gap;
            if (top + h > header.getHeight() - dp(4)) return;
            paint.setStyle(Paint.Style.FILL);
            paint.setPathEffect(null);
            paint.setTypeface(AndroidUtilities.bold());
            paint.setTextSize(dp(12));
            float half = paint.measureText(hint) / 2f + dp(11);
            if (half * 2f > w - dp(8)) return;
            paint.setColor(style.hero);
            canvas.drawRoundRect(w / 2f - half, top, w / 2f + half, top + h, h / 2f, h / 2f, paint);
            paint.setColor(style.text);
            canvas.drawText(hint, w / 2f - paint.measureText(hint) / 2f,
                    top + (h - paint.ascent() - paint.descent()) / 2f, paint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter colorFilter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

}
