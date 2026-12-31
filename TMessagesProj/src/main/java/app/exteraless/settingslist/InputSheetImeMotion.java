package app.exteraless.settingslist;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import org.telegram.ui.ActionBar.AdjustPanLayoutHelper;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * FLIP compensation for an input sheet whose window resizes for the keyboard.
 * The view is laid out at its final position; the IME supplies the motion
 * instead of letting Android show that final position for an entire frame.
 * Opt-in only: normal bottom sheets retain their own drag/open animations.
 */
final class InputSheetImeMotion {
    private final View root;
    private final View sheet;
    private final BooleanSupplier alive;
    private final BooleanSupplier keyboardVisible;
    private boolean ready;
    private boolean previousKeyboard;
    private Object nativeAnimation;
    private boolean nativeStarted;
    private ValueAnimator fallback;
    private float fromTop, toTop;

    InputSheetImeMotion(View root, View sheet, BooleanSupplier alive, BooleanSupplier keyboardVisible) {
        this.root = root;
        this.sheet = sheet;
        this.alive = alive;
        this.keyboardVisible = keyboardVisible;
        sheet.addOnLayoutChangeListener(this::layoutChanged);
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View view) {}
            @Override public void onViewDetachedFromWindow(@NonNull View view) {
                ready = false;
                nativeAnimation = null;
                nativeStarted = false;
                cancelFallback();
                if (Build.VERSION.SDK_INT >= 30) PlatformIme.clear(root);
            }
        });
        if (Build.VERSION.SDK_INT >= 30) PlatformIme.attach(root, this);
    }

    /** Do not compete for translationY until the sheet's own entrance animation ends. */
    void opened() {
        ready = true;
        previousKeyboard = keyboardVisible.getAsBoolean();
    }

    boolean moving() {
        return nativeAnimation != null || fallback != null;
    }

    private boolean usable() {
        return ready && alive.getAsBoolean() && root.isAttachedToWindow();
    }

    private void translate(float offset) {
        if (!usable()) return;
        sheet.setTranslationY(offset);
        root.invalidate();
    }

    void prepare(Object animation) {
        if (!usable()) return;
        // The visible position includes unfinished compensation from any
        // earlier show/hide; reversing direction must not jump to its target.
        fromTop = sheet.getTop() + sheet.getTranslationY();
        cancelFallback();
        nativeAnimation = animation;
        nativeStarted = false;
    }

    void start(Object animation) {
        if (nativeAnimation != animation || !usable()) return;
        toTop = sheet.getTop();
        nativeStarted = true;
        translate(fromTop - toTop);
    }

    void progress(Object animation, float interpolatedFraction) {
        if (nativeAnimation != animation || !nativeStarted || !usable()) return;
        float fraction = Math.max(0f, Math.min(1f, interpolatedFraction));
        float visibleTop = fromTop + (toTop - fromTop) * fraction;
        // Use the *current* layout position so resize passes don't add
        // their own displacement on top of the keyboard's movement.
        translate(visibleTop - sheet.getTop());
    }

    void end(Object animation) {
        if (nativeAnimation != animation) return;
        nativeAnimation = null;
        nativeStarted = false;
        // The previous IME's end can be called immediately before a reversed
        // animation prepares. Let that prepare capture the visible position.
        sheet.postOnAnimation(() -> {
            if (nativeAnimation == null && fallback == null) translate(0);
        });
    }

    private void cancelFallback() {
        ValueAnimator old = fallback;
        fallback = null;
        if (old != null) old.cancel();
    }

    private void layoutChanged(View view, int l, int t, int r, int b, int oldL, int oldT, int oldR, int oldB) {
        boolean shown = keyboardVisible.getAsBoolean();
        boolean keyboardLayout = shown || previousKeyboard;
        previousKeyboard = shown;
        if (!usable() || nativeAnimation != null || !keyboardLayout || t == oldT) return;
        // Pre-Android 11 and IMEs that don't send a WindowInsetsAnimation:
        // translate the new layout back to the last visible top, then settle.
        float offset = oldT + sheet.getTranslationY() - t;
        cancelFallback();
        translate(offset);
        if (offset == 0f) return;
        ValueAnimator motion = ValueAnimator.ofFloat(offset, 0f);
        fallback = motion;
        motion.setDuration(AdjustPanLayoutHelper.keyboardDuration);
        motion.setInterpolator(AdjustPanLayoutHelper.keyboardInterpolator);
        motion.addUpdateListener(value -> {
            if (fallback == motion) translate((float) value.getAnimatedValue());
        });
        motion.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (fallback != motion) return;
                fallback = null;
                translate(0);
            }
        });
        motion.start();
    }

    @RequiresApi(30)
    private static final class PlatformIme extends WindowInsetsAnimation.Callback {
        private final InputSheetImeMotion motion;

        static void attach(View root, InputSheetImeMotion motion) {
            root.setWindowInsetsAnimationCallback(new PlatformIme(motion));
        }

        static void clear(View root) {
            root.setWindowInsetsAnimationCallback(null);
        }

        PlatformIme(InputSheetImeMotion motion) {
            super(DISPATCH_MODE_CONTINUE_ON_SUBTREE);
            this.motion = motion;
        }

        private boolean ime(WindowInsetsAnimation animation) {
            return (animation.getTypeMask() & WindowInsets.Type.ime()) != 0;
        }

        @Override public void onPrepare(@NonNull WindowInsetsAnimation animation) {
            if (ime(animation)) motion.prepare(animation);
        }

        @NonNull @Override
        public WindowInsetsAnimation.Bounds onStart(@NonNull WindowInsetsAnimation animation, @NonNull WindowInsetsAnimation.Bounds bounds) {
            if (ime(animation)) motion.start(animation);
            return bounds;
        }

        @NonNull @Override
        public WindowInsets onProgress(@NonNull WindowInsets insets, @NonNull List<WindowInsetsAnimation> runningAnimations) {
            for (WindowInsetsAnimation animation : runningAnimations) {
                if (animation == motion.nativeAnimation) {
                    motion.progress(animation, animation.getInterpolatedFraction());
                    break;
                }
            }
            return insets;
        }

        @Override public void onEnd(@NonNull WindowInsetsAnimation animation) {
            if (ime(animation)) motion.end(animation);
        }
    }
}
