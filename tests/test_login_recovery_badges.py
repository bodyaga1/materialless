"""Exercise delayed login callbacks with the restored animations and static fallback."""
import shutil
import subprocess
from pathlib import Path

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
UI = ROOT / "TMessagesProj/src/main/java/org/telegram/ui"

HARNESS = r"""
import java.util.HashMap;
public class LoginRecoveryBadgesTest {
    static final int SHOW_DELAY = 150;
    static int dp(int value) { return value; }
    static class Context {}
    static class LoginTheme {
        static boolean active;
        static boolean isActive() { return active; }
        static int primary() { return 1; }
        static int onPrimary() { return 2; }
    }
    static class R {
        static class drawable { static final int outline_shield_plain_24 = 1, msg_email_solar = 2; }
        static class raw { static final int tsv_setup_intro = 3, tsv_setup_mail = 4; }
    }
    static class ExpressiveStyle {
        static Object settingsBadge(int i, int color) { return new Object(); }
    }
    static class AndroidUtilities {
        static Runnable pending;
        static int dp(int value) { return value; }
        static void runOnUIThread(Runnable task, int delay) {
            check(delay == SHOW_DELAY && pending == null, "Expected one delayed onShow callback");
            pending = task;
        }
        static void showKeyboard(Field value) { value.keyboard++; }
        static void runPending() {
            Runnable task = pending;
            pending = null;
            task.run();
        }
    }
    static class ImageView {
        int resource;
        public void setImageResource(int id) { resource = id; }
        void setImageDrawable(RLottieDrawable d) {}
        void setBackground(Object background) {}
        void setColorFilter(int color) {}
        void setPadding(int l, int t, int r, int b) {}
    }
    static class ImageReceiver {
        void onDetachedFromWindow() {}
        void startAnimation() { throw new AssertionError("Unexpected image receiver"); }
    }
    static class RLottieDrawable {
        final int resource, width, height;
        int resets, starts;
        RLottieDrawable(int id, int w, int h, boolean flag, int[] colors) {
            resource = id;
            width = w;
            height = h;
        }
        void setMasterParent(RLottieImageView view) {}
        void setAutoRepeat(int repeats) {}
        void beginApplyLayerColors() {}
        void setLayerColor(String key, Integer color) {}
        void commitApplyLayerColors() {}
        void setAllowDecodeSingleFrame(boolean value) {}
        void setCurrentFrame(int frame, boolean async) {
            check(frame == 0 && !async, "Classic frame reset must be preserved");
            resets++;
        }
        void start() { starts++; }
    }
    static class RLottieImageView extends ImageView {
        RLottieImageView(Context context) {}
        private RLottieDrawable drawable;
        private ImageReceiver imageReceiver;
        private boolean autoRepeat, playing, startOnAttach;
        private boolean attachedToWindow = true;
        private HashMap<String, Integer> layerColors;
        // PRODUCTION_LOTTIE
    }
    static class Field {
        int focused, selection, keyboard;
        int length() { return 4; }
        void setSelection(int value) { selection = value; }
        void requestFocus() { focused++; }
    }
    static class Fields {
        Field[] codeField = { new Field() };
    }
    static class SlideView {
        int shows;
        public void onShow() { shows++; }
    }
    // PRODUCTION_HELPER
    static class Screen extends SlideView {
        RLottieImageView lockImageView, inboxImageView;
        Field codeField = new Field(), emailField = new Field();
        Fields codeFieldContainer = new Fields();
        static void showKeyboard(Field field) { AndroidUtilities.showKeyboard(field); }
        Screen(Context context) {
            // PRODUCTION_CONSTRUCTOR
        }
        // PRODUCTION_SHOW
    }
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        for (boolean active : new boolean[] {false, true}) {
            LoginTheme.active = active;
            for (boolean staticFallback : new boolean[] {false, true}) {
                Screen view = new Screen(new Context());
                RLottieImageView badge = view.BADGE;
                RLottieDrawable animation = badge.getAnimatedDrawable();
                // Both modes use Telegram's original animation since the deliberate
                // password (Beta 6) and email / recovery (Beta 9) design restorations.
                check(badge.resource == 0 && animation != null &&
                        animation.resource == ANIMATION_RESOURCE && animation.width == 120 && animation.height == 120,
                    "Constructor must preserve the restored 120dp Telegram animation in both themes");
                check(!badge.autoRepeat, "The badge must not repeat continuously");
                // Also exercise the actual null-drawable guard, independently of the
                // current constructor's animation-only design.
                if (staticFallback) {
                    badge.setImageResource(R.drawable.msg_email_solar);
                    check(badge.getAnimatedDrawable() == null && !badge.playing, "Static fallback must be inert");
                }
                Field focus = FOCUS;
                for (int visit = 1; visit <= 2; visit++) {
                    view.onShow();
                    check(focus.focused == visit - 1, "Focus must wait for delayed callback");
                    check(animation.resets == (staticFallback ? 0 : visit - 1) &&
                            animation.starts == (staticFallback ? 0 : visit - 1),
                        "Lottie restart must wait for delayed callback");
                    AndroidUtilities.runPending();
                    check(view.shows == visit && focus.focused == visit, "Focus lost after delayed callback");
                    EXTRA_CHECKS
                    if (staticFallback) {
                        check(badge.getAnimatedDrawable() == null && badge.resource == R.drawable.msg_email_solar &&
                                !badge.playing && animation.starts == 0 && animation.resets == 0,
                            "Static fallback must stay static and never restart a stale animation");
                    } else {
                        check(badge.getAnimatedDrawable() == animation && animation.resets == visit &&
                                animation.starts == visit && badge.playing,
                            "The standard animation must restart on each visit");
                    }
                }
            }
        }
    }
}
"""


@pytest.mark.parametrize("screen,badge,focus,extra", [
    ("LoginActivityPasswordView", "lockImageView", "view.codeField",
     'check(focus.selection == 4 && focus.keyboard == visit, "Password cursor/keyboard lost");'),
    ("LoginActivitySetupEmail", "inboxImageView", "view.emailField",
     'check(focus.keyboard == visit, "Email keyboard lost");'),
    ("LoginActivityRecoverView", "inboxImageView", "view.codeFieldContainer.codeField[0]",
     'check(focus.keyboard == 0, "Recovery must preserve focus without an explicit keyboard request");'),
])
def test_login_badge_callbacks_preserve_focus_and_animation(tmp_path, screen, badge, focus, extra):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    source = (UI / "LoginActivity.java").read_text(encoding="utf-8")
    lottie = (UI / "Components/RLottieImageView.java").read_text(encoding="utf-8")
    after = "public class " + screen + " extends SlideView"
    begin = source.index(badge + " = new RLottieImageView(context);", source.index(after))
    finish = source.index(badge + ".setAutoRepeat(false);", begin) + len(badge + ".setAutoRepeat(false);")
    methods = "\n".join(java_block(lottie, signature) for signature in (
        "public void setImageResource(int resId)", "public RLottieDrawable getAnimatedDrawable()",
        "public void setAnimation(int resId, int w, int h)",
        "public void setAnimation(int resId, int w, int h, int[] colorReplacement)",
        "public void setAnimation(RLottieDrawable lottieDrawable)",
        "public void setAutoRepeat(boolean repeat)", "public void playAnimation()",
    ))
    helper_signature = "private static void restartLoginBadgeAnimation(RLottieImageView imageView)"
    helper = java_block(source, helper_signature) if helper_signature in source else ""
    harness = tmp_path / "LoginRecoveryBadgesTest.java"
    harness.write_text(HARNESS.replace("// PRODUCTION_LOTTIE", methods)
                       .replace("// PRODUCTION_HELPER", helper)
                       .replace("// PRODUCTION_CONSTRUCTOR", source[begin:finish])
                       .replace("// PRODUCTION_SHOW", java_block(source, "public void onShow()", after))
                       .replace("view.BADGE", "view." + badge).replace("FOCUS", focus)
                       .replace("EXTRA_CHECKS", extra)
                       .replace("ANIMATION_RESOURCE", "R.raw.tsv_setup_intro" if badge == "lockImageView" else "R.raw.tsv_setup_mail"),
                       encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(tmp_path), str(harness)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "LoginRecoveryBadgesTest"], check=True)
