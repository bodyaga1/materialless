package app.exteraless.appearance;

import android.view.View;

import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import com.exteragram.messenger.utils.ui.material.Material3Tokens;

import java.util.function.Consumer;

/** Opt-in M3 Expressive motion for a normalized visual state. Existing player and
 * recorder animations are not modified. Retargeting keeps the live spring velocity. */
public final class MaterialSpring {
    public enum Speed { FAST, DEFAULT, SLOW }

    private final View owner;
    private final Speed speed;
    private final boolean effects;
    private final Consumer<Float> onFrame;
    private final FloatValueHolder holder;
    private final SpringAnimation animation;
    private float value;
    private float target;
    private Runnable detachedAction;
    private final View.OnAttachStateChangeListener attachment = new View.OnAttachStateChangeListener() {
        @Override public void onViewAttachedToWindow(View v) {}
        @Override public void onViewDetachedFromWindow(View v) {
            if (detachedAction != null) detachedAction.run();
            else snapTo(target);
        }
    };

    public MaterialSpring(View owner, Speed speed, boolean effects, float initial, Consumer<Float> onFrame) {
        this.owner = owner;
        this.speed = speed;
        this.effects = effects;
        this.onFrame = onFrame;
        value = target = unit(initial);
        holder = new FloatValueHolder(value);
        animation = new SpringAnimation(holder);
        animation.setMinimumVisibleChange(Material3Tokens.MIN_VISIBLE_CHANGE);
        animation.setSpring(force(speed, effects));
        animation.addUpdateListener((a, position, velocity) -> {
            if (!canAnimate()) {
                snapTo(target);
            } else {
                publish(position);
            }
        });
        animation.addEndListener((a, cancelled, position, velocity) -> {
            owner.removeOnAttachStateChangeListener(attachment);
            if (!cancelled) publish(target);
        });
    }

    /** Values match the AndroidX M3 Expressive spatial/effects tokens, extended
     * with the existing materialless animation preset speed and bounce preference.
     * https://android.googlesource.com/platform/frameworks/support/+/HEAD/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ExpressiveMotionTokens.kt */
    public static SpringForce force(Speed speed, boolean effects) {
        float damping = effects ? Material3Tokens.EFFECTS_DAMPING : switch (speed) {
            case FAST -> Material3Tokens.FAST_SPATIAL_DAMPING;
            case DEFAULT -> Material3Tokens.DEFAULT_SPATIAL_DAMPING;
            case SLOW -> .8f;
        };
        float stiffness = effects ? switch (speed) {
            case FAST -> 3800f;
            case DEFAULT -> Material3Tokens.EFFECTS_STIFFNESS;
            case SLOW -> 800f;
        } : switch (speed) {
            case FAST -> Material3Tokens.FAST_SPATIAL_STIFFNESS;
            case DEFAULT -> Material3Tokens.DEFAULT_SPATIAL_STIFFNESS;
            case SLOW -> 200f;
        };
        MotionPreset preset = MaterialMotion.preset();
        float timeScale = preset.duration(1000) / 1000f;
        return new SpringForce(0f)
                .setDampingRatio(1f - (1f - damping) * preset.tension(1f))
                .setStiffness(stiffness / (timeScale * timeScale));
    }

    private boolean canAnimate() {
        return MaterialMotion.enabled() && owner.isAttachedToWindow() && owner.isShown();
    }

    private static float unit(float value) {
        return Float.isFinite(value) ? Math.max(0f, Math.min(1f, value)) : 0f;
    }

    private void publish(float position) {
        float next = unit(position);
        if (next != value) {
            value = next;
            onFrame.accept(value);
        }
    }

    /** Transient gestures can clear their pressed state instead of settling to their last target. */
    public void setDetachedAction(Runnable action) { detachedAction = action; }

    public float value() { return value; }
    public boolean isRunning() { return animation.isRunning(); }

    public void animateTo(float next) {
        next = unit(next);
        if (!canAnimate()) {
            snapTo(next);
            return;
        }
        if (target == next && (isRunning() || value == next)) return;
        target = next;
        SpringForce spec = force(speed, effects);
        animation.getSpring().setDampingRatio(spec.getDampingRatio()).setStiffness(spec.getStiffness());
        if (!isRunning()) {
            animation.setStartValue(holder.getValue());
            animation.setStartVelocity(0f);
            owner.addOnAttachStateChangeListener(attachment);
        }
        animation.animateToFinalPosition(next);
    }

    public void snapTo(float next) {
        target = unit(next);
        animation.cancel();
        owner.removeOnAttachStateChangeListener(attachment);
        holder.setValue(target);
        publish(target);
    }

    public void cancel() { snapTo(value); }
}
