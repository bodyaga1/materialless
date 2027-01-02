public class ProfileDropdownMotionTest {
    static class Build { static class VERSION { static int SDK_INT = 31; } }
    static class AndroidUtilities {
        static int dp(int value) { return value; }
        static class Size { int y = 800; }
        static Size displaySize = new Size();
    }
    static class Shader { enum TileMode { CLAMP } }
    static class RenderEffect {
        final float radius;
        RenderEffect(float radius) { this.radius = radius; }
        static RenderEffect createBlurEffect(float x, float y, Shader.TileMode mode) {
            if (x != y) throw new AssertionError("Background blur must be uniform");
            return new RenderEffect(x);
        }
    }
    static class View {
        boolean hardware = true;
        RenderEffect effect;
        float translationY, alpha = 1f;
        boolean isHardwareAccelerated() { return hardware; }
        void setRenderEffect(RenderEffect effect) { this.effect = effect; }
        int getMeasuredWidth() { return 400; }
        int getMeasuredHeight() { return 800; }
        void setTranslationY(float value) { translationY = value; }
        void setAlpha(float value) { alpha = value; }
    }

    // PRODUCTION_MOTION

    static class Gesture {
        final View containerView = new View();
        final View behind = new View();
        final ProfileDropdownMotion profileBackMotion = new ProfileDropdownMotion(behind);
        float profileBackProgress, innerTranslationX;

        float clamp01(float value) { return Math.max(0f, Math.min(1f, value)); }
        void setInnerTranslationX(float value) { innerTranslationX = value; }

        // PRODUCTION_GESTURE
    }

    public static void main(String[] args) {
        View view = new View();
        ProfileDropdownMotion motion = new ProfileDropdownMotion(view);
        check(ProfileDropdownMotion.offset(800, 0) == -800, "Open from above");
        check(ProfileDropdownMotion.offset(800, 1) == 0, "Final position");
        check(ProfileDropdownMotion.alpha(-1) == 0 && ProfileDropdownMotion.alpha(2) == 1, "Clamped opacity");
        check(ProfileDropdownMotion.alpha(.1f) < .1f && ProfileDropdownMotion.alpha(.9f) > .9f, "Soft fade endpoints");
        check(ProfileDropdownMotion.controlsAlpha(.65f) == 0f, "Controls stay hidden during the first part");
        check(Math.abs(ProfileDropdownMotion.controlsAlpha(.81f) - .5f) < .001f, "Controls fade in late");
        check(ProfileDropdownMotion.controlsAlpha(1f) == 1f, "Controls finish fully visible");
        motion.updateOpening(.5f);
        check(view.effect != null && view.effect.radius == 12, "Opening reaches full blur");
        motion.updateOpening(1f);
        check(view.effect != null && view.effect.radius == 12, "Chat stays blurred until the profile covers it");
        motion.clear();
        check(view.effect == null, "Removing the hidden source clears its blur");
        motion.update(.5f);
        check(view.effect != null && view.effect.radius == 12, "Mid-transition blur");
        motion.update(1f);
        check(view.effect == null, "Opening ends with no blur");
        motion.update(.5f);
        motion.update(0f);
        check(view.effect == null, "Closing ends with no blur");
        motion.update(.5f);
        motion.clear();
        check(view.effect == null, "Cancellation clears blur");
        Build.VERSION.SDK_INT = 30;
        motion.update(.5f);
        check(view.effect == null, "Older Android fallback");
        Build.VERSION.SDK_INT = 31;
        view.hardware = false;
        motion.update(.5f);
        check(view.effect == null, "Software rendering fallback");

        Gesture gesture = new Gesture();
        gesture.applyProfileBackProgress(.5f);
        check(gesture.containerView.translationY == -400 && gesture.containerView.alpha == 1f,
                "Back gesture moves the opaque profile upward with progress");
        check(gesture.innerTranslationX == 200 && gesture.behind.effect != null,
                "Navigation progress and background blur follow the gesture");
        gesture.applyProfileBackProgress(.25f);
        check(gesture.containerView.translationY == -200 && gesture.containerView.alpha == 1f,
                "Reversing the gesture restores the profile continuously");
        gesture.applyProfileBackProgress(0f);
        check(gesture.containerView.translationY == 0 && gesture.containerView.alpha == 1f && gesture.behind.effect == null,
                "Cancellation restores the visible profile and clears blur");
        gesture.applyProfileBackProgress(1f);
        check(gesture.containerView.translationY == -800 && gesture.containerView.alpha == 1f && gesture.behind.effect == null,
                "Completion fully reveals the previous screen by moving the opaque profile offscreen");
    }

    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
