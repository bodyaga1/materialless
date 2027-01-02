package app.exteraless.appearance;

import android.animation.ValueAnimator;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;

import java.util.Arrays;
import android.util.StateSet;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;

/** Shape-state feedback shared by profile actions. Hit targets and content never change. */
public final class PressMorph {
    private PressMorph() {}

    public static float radius(float normal, float pressed, float progress) {
        return normal + (Math.min(normal, pressed) - normal) * Math.max(0f, Math.min(1f, progress));
    }

    /** Connected menu rows also round their small inner corners when pressed. */
    public static float groupedRadius(float normal, float pressed, float progress) {
        return normal + (pressed - normal) * Math.max(0f, Math.min(1f, progress));
    }

    /** A reversible transition; even a tap shorter than a frame gets a small visible pulse. */
    public static final class Progress {
        private final View host;
        private final Runnable invalidate;
        private ValueAnimator animator;
        private final MaterialSpring spring;
        private float value;
        private boolean pressed;

        public Progress(View host, Runnable invalidate) {
            this(host, invalidate, false);
        }

        private Progress(View host, Runnable invalidate, boolean grouped) {
            this.host = host;
            this.invalidate = invalidate;
            // Legacy/flat and music-card Progress retain their existing timing.
            spring = grouped ? new MaterialSpring(host, MaterialSpring.Speed.FAST, false, 0f, frame -> {
                value = frame;
                invalidate.run();
            }) : null;
            if (spring != null) spring.setDetachedAction(this::reset);
        }

        public float value() {
            return MaterialMotion.enabled() ? value : 0f;
        }

        public void setPressed(boolean next) {
            setPressed(next, true);
        }

        public void setPressed(boolean next, boolean pulseShortRelease) {
            if (!host.isAttachedToWindow() || !MaterialMotion.enabled()) {
                reset();
                return;
            }
            if (pressed == next) return;
            pressed = next;
            boolean fromTween = animator != null;
            if (fromTween) {
                animator.cancel();
                animator = null;
            }
            boolean pulse = !next && pulseShortRelease && value < .35f;
            if (spring != null) {
                if (fromTween) spring.snapTo(value);
                if (!pulse) {
                    spring.animateTo(next ? 1f : 0f);
                    return;
                }
                // A tap shorter than a frame needs a visible brief pulse, not
                // a spring that retargets to zero before it has moved at all.
                spring.cancel();
            }
            animator = next ? ValueAnimator.ofFloat(value, 1f)
                    : pulse ? ValueAnimator.ofFloat(value, .35f, 0f)
                    : ValueAnimator.ofFloat(value, 0f);
            animator.setDuration(MaterialMotion.duration(next ? 110 : pulse ? 210 : 190));
            animator.setInterpolator(MaterialMotion.easing(MaterialMotion.ROUTE_EASING));
            animator.addUpdateListener(a -> {
                if (!host.isAttachedToWindow() || !host.isShown() || !MaterialMotion.enabled()) {
                    reset();
                    return;
                }
                value = (float) a.getAnimatedValue();
                invalidate.run();
            });
            animator.start();
        }

        public void reset() {
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
            pressed = false;
            if (spring != null) spring.snapTo(0f);
            if (value != 0f) {
                value = 0f;
                invalidate.run();
            }
        }
    }

    /** One shape animation and a bounded state layer; no independent hardware ripple. */
    public static final class Surface extends LayerDrawable {
        private final GradientDrawable body;
        private final GradientDrawable stateLayer;
        private final float[] normalDp;
        private final float pressedDp;
        private int stateColor;
        private boolean pressed, focused;
        private final boolean allCorners;
        private final float[] normal;
        private final float[] current = new float[8];
        private final float pressedRadius;
        private final boolean uniform;
        private final Progress progress;
        private final View host;
        private Runnable follower;

        public Surface(View host, GradientDrawable body, int ripple, float pressedDp, float... normalDp) {
            this(host, body, ripple, pressedDp, false, normalDp);
        }

        private Surface(View host, GradientDrawable body, int ripple, float pressedDp, boolean allCorners, float... normalDp) {
            super(new android.graphics.drawable.Drawable[]{body, new GradientDrawable()});
            stateLayer = (GradientDrawable) getDrawable(1);
            this.normalDp = normalDp.clone();
            this.pressedDp = pressedDp;
            this.allCorners = allCorners;
            stateColor = ripple;
            this.host = host;
            this.body = body;
            this.pressedRadius = AndroidUtilities.dpf2(pressedDp);
            uniform = normalDp.length == 1;
            normal = new float[8];
            for (int i = 0; i < 8; i++) normal[i] = AndroidUtilities.dpf2(normalDp[uniform ? 0 : i / 2]);
            progress = new Progress(host, this::updateShape, allCorners);
            updateShape();
        }

        /** Rebinding a profile with the same geometry must not restart a press. */
        public static Surface flat(View host, int fill, int ink, float pressedDp, float... normalDp) {
            return flat(host, fill, ink, pressedDp, false, normalDp);
        }

        /** For grouped action rows, even an interior 4dp corner must visibly morph. */
        public static Surface grouped(View host, int fill, int ink, float pressedDp, float... normalDp) {
            return flat(host, fill, ink, pressedDp, true, normalDp);
        }

        private static Surface flat(View host, int fill, int ink, float pressedDp, boolean allCorners, float... normalDp) {
            int stateColor = (ink & 0xffffff) | 0x14000000;
            if (host.getBackground() instanceof Surface current
                    && current.allCorners == allCorners && current.pressedDp == pressedDp && Arrays.equals(current.normalDp, normalDp)) {
                if (current.body.getColor() == null || current.body.getColor().getDefaultColor() != fill) {
                    current.body.setColor(fill);
                }
                current.stateColor = stateColor;
                current.updateShape();
                return current;
            }
            GradientDrawable body = new GradientDrawable();
            body.setColor(fill);
            return new Surface(host, body, stateColor, pressedDp, allCorners, normalDp);
        }

        /** Theme-owned selectors can preserve their exact ink and opacity. */
        public void setStateLayerColor(int color) {
            if (stateColor == color) return;
            stateColor = color;
            updateShape();
        }

        public void setFollower(Runnable follower) {
            this.follower = follower;
        }

        public float value() {
            return progress.value();
        }

        private void updateShape() {
            for (int i = 0; i < 8; i++) current[i] = allCorners
                    ? groupedRadius(normal[i], pressedRadius, progress.value())
                    : radius(normal[i], pressedRadius, progress.value());
            if (uniform) {
                body.setCornerRadius(current[0]);
                stateLayer.setCornerRadius(current[0]);
            } else {
                body.setCornerRadii(current);
                stateLayer.setCornerRadii(current);
            }
            float opacity = MaterialMotion.enabled() ? progress.value() : pressed ? 1f : 0f;
            if (focused) opacity = Math.max(opacity, .8f);
            stateLayer.setColor((stateColor & 0xffffff) | (Math.round(Color.alpha(stateColor) * opacity) << 24));
            host.invalidateOutline();
            invalidateSelf();
            if (follower != null) follower.run();
        }

        @Override public void getOutline(Outline outline) { body.getOutline(outline); }

        @Override public boolean isStateful() { return true; }

        @Override protected boolean onStateChange(int[] state) {
            boolean changed = super.onStateChange(state);
            if (progress != null) {
                pressed = StateSet.stateSetMatches(
                        new int[]{android.R.attr.state_enabled, android.R.attr.state_pressed}, state);
                boolean nextFocused = StateSet.stateSetMatches(
                        new int[]{android.R.attr.state_enabled, android.R.attr.state_focused}, state);
                boolean focusChanged = nextFocused != focused;
                focused = nextFocused;
                progress.setPressed(pressed);
                if (focusChanged || !MaterialMotion.enabled()) updateShape();
            }
            return changed;
        }

        @Override public boolean setVisible(boolean visible, boolean restart) {
            if (!visible && progress != null) {
                pressed = false;
                focused = false;
                progress.reset();
                updateShape();
            }
            return super.setVisible(visible, restart);
        }

        @Override public void jumpToCurrentState() {
            super.jumpToCurrentState();
            if (progress != null && !host.isAttachedToWindow()) {
                pressed = false;
                focused = false;
                progress.reset();
                updateShape();
            }
        }
    }
}
