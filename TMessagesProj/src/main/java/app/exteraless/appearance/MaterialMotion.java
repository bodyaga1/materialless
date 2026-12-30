package app.exteraless.appearance;

import android.animation.ValueAnimator;
import android.os.Build;
import android.view.View;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.MessagesController;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.ScaleStateListAnimator;

import app.exteraless.features.BuiltInFeatures;

/** Timings shared by Material controls. Decorative motion follows the system and Telegram. */
public final class MaterialMotion {
    public static final int PRESS = 120, EXIT = 160, ENTER = 240, EMPHASIS = 320;
    public static final Interpolator ROUTE_EASING = new CubicBezierInterpolator(.2, 0, 0, 1);

    public static final String PRESET = "material_motion_preset";
    private static final Interpolator SMOOTH_EASING = new CubicBezierInterpolator(.35, 0, .35, 1);
    private static final Interpolator FAST_EASING = new CubicBezierInterpolator(.1, 0, .2, 1);
    private static final Interpolator MINIMAL_EASING = new CubicBezierInterpolator(.25, .1, .25, 1);

    private MaterialMotion() {}

    public static MotionPreset preset() {
        try {
            return MotionPreset.fromId(BuiltInFeatures.integer(PRESET, 0));
        } catch (ClassCastException ignored) {
            return MotionPreset.SPRING;
        }
    }

    public static void savePreset(MotionPreset preset) {
        BuiltInFeatures.setInt(PRESET, preset.ordinal());
    }

    public static int duration(int original) {
        return enabled() ? preset().duration(original) : 0;
    }

    /** Layout values always remain monotone and bounded. Bounce is reserved for press release. */
    public static Interpolator easing(Interpolator original) {
        return switch (preset()) {
            case SPRING -> original;
            case SMOOTH -> SMOOTH_EASING;
            case FAST -> FAST_EASING;
            case MINIMAL -> MINIMAL_EASING;
        };
    }

    public static void applyPress(View view, float scale, float tension) {
        if (!enabled()) {
            ScaleStateListAnimator.reset(view);
            view.setScaleX(1f);
            view.setScaleY(1f);
            return;
        }
        MotionPreset preset = preset();
        float bounce = preset.tension(tension);
        ScaleStateListAnimator.apply(view, preset.pressDepth(scale), preset.duration(80), preset.duration(350),
                bounce > 0f ? new OvershootInterpolator(bounce) : easing(ROUTE_EASING));
    }

    public static boolean enabled() {
        return (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())
                && BuiltInFeatures.materialMotion()
                && !LiteMode.isPowerSaverApplied()
                && MessagesController.getGlobalMainSettings().getBoolean("view_animations", true);
    }

    /** A local staged demo obeys system/power-saving motion policies, not the old saved master setting. */
    public static boolean previewAllowed() {
        return (Build.VERSION.SDK_INT >= 26 ? ValueAnimator.areAnimatorsEnabled()
                : AndroidUtilities.getAnimatorDurationScale() > 0f)
                && !LiteMode.isPowerSaverApplied()
                && MessagesController.getGlobalMainSettings().getBoolean("view_animations", true);
    }

    public static boolean scrollAppear() {
        return enabled() && BuiltInFeatures.scrollAppear();
    }

    public static boolean scrollBlur() {
        return enabled() && BuiltInFeatures.scrollBlur();
    }

    public static boolean expressive() {
        return BuiltInFeatures.expressiveSettings() && enabled();
    }

    public static boolean navigationTransitions() {
        return BuiltInFeatures.springNavigation() && expressive();
    }

    /** Same press depth as expressive settings rows; passive cards do not advertise a fake click. */
    public static void pressCard(View view, boolean passive) {
        applyPress(view, .06f, .9f);
        if (!passive) return;
        if (!enabled()) return;
        final int slop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
        view.setOnTouchListener(new View.OnTouchListener() {
            private boolean tracking;
            private float x, y;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        applyPress(v, .06f, .9f);
                        tracking = enabled();
                        x = e.getRawX();
                        y = e.getRawY();
                        v.setPressed(tracking);
                        return tracking;
                    case MotionEvent.ACTION_MOVE:
                        if (tracking && (Math.abs(e.getRawX() - x) > slop || Math.abs(e.getRawY() - y) > slop)) {
                            v.setPressed(false);
                        }
                        return tracking;
                    case MotionEvent.ACTION_POINTER_DOWN:
                        v.setPressed(false);
                        return tracking;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        final boolean handled = tracking;
                        tracking = false;
                        v.setPressed(false);
                        return handled;
                }
                return tracking;
            }
        });
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                v.setPressed(false);
                v.jumpDrawablesToCurrentState();
            }
        });
    }

    public static void changed(View text, int distance) {
        text.animate().cancel();
        if (!text.isAttachedToWindow() || !enabled()) {
            text.setTranslationY(0);
            text.setAlpha(1f);
            return;
        }
        text.setTranslationY(AndroidUtilities.dp(distance) * preset().pressDepth(1f));
        text.setAlpha(.65f);
        text.animate().alpha(1f).translationY(0).setStartDelay(0).setDuration(duration(ENTER))
                .setInterpolator(easing(CubicBezierInterpolator.EASE_OUT_QUINT)).start();
    }
}
