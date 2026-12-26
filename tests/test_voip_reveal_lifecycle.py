"""Check that detached call background callbacks cannot restart infinite animations."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
GRADIENT = ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/Components/voip/VoIpGradientLayout.java'

HARNESS = r"""
import java.util.ArrayList;
import java.util.function.Consumer;

public final class VoipRevealLifecycleTest {
    static class View {
        protected void onAttachedToWindow() {}
        protected void onDetachedFromWindow() {}
        void invalidate() {}
    }

    static class Animator {
        int starts, cancels, pauses;
        void start() { starts++; }
        void cancel() { cancels++; }
        void pause() { pauses++; }
    }

    static final class AnimatorSet extends Animator {
        void playTogether(Animator... animators) {}
        void setInterpolator(LinearInterpolator interpolator) {}
        void setDuration(int duration) {}
    }
    static final class LinearInterpolator {}

    static final class ValueAnimator extends Animator {
        static final int INFINITE = -1, RESTART = 1;
        static ValueAnimator lastCreated;
        final ArrayList<AnimatorListenerAdapter> listeners = new ArrayList<>();
        Consumer<ValueAnimator> update;
        double endValue;
        int duration;
        boolean running;
        static ValueAnimator ofFloat(float from, float to) {
            lastCreated = new ValueAnimator();
            lastCreated.endValue = to;
            return lastCreated;
        }
        static ValueAnimator ofInt(int... values) {
            return ofFloat(values[0], values[values.length - 1]);
        }
        void addUpdateListener(Consumer<ValueAnimator> listener) { update = listener; }
        void removeAllUpdateListeners() { update = null; }
        void addListener(AnimatorListenerAdapter listener) { listeners.add(listener); }
        void removeAllListeners() { listeners.clear(); }
        float getAnimatedValue() { return (float) endValue; }
        void setDuration(int value) { duration = value; }
        void setRepeatCount(int count) {}
        void setRepeatMode(int mode) {}
        void setInterpolator(LinearInterpolator interpolator) {}
        @Override void start() {
            super.start();
            running = true;
            if (duration == 0) complete();
        }
        @Override void cancel() { super.cancel(); complete(); }
        void complete() {
            if (!running) return;
            running = false;
            for (AnimatorListenerAdapter listener : new ArrayList<>(listeners)) {
                listener.onAnimationEnd(this);
            }
        }
    }

    static class AnimatorListenerAdapter {
        public void onAnimationEnd(Animator animation) {}
    }
    static final class AndroidUtilities {
        static final Point displaySize = new Point();
        static int statusBarHeight, navigationBarHeight;
        static final class Point { int x = 1080, y = 2400; }
    }
    enum GradientState { CALLING, CONNECTED, BAD_CONNECTION }
    static final class BackgroundProvider {
        boolean revealing;
        void setReveal(boolean reveal) { revealing = reveal; }
        void cancelVideoTransition() {}
        void invalidateViews() {}
    }

    static final class Layout extends View {
        final BackgroundProvider backgroundProvider = new BackgroundProvider();
        final AnimatorSet defaultAnimatorSet = new AnimatorSet();
        AnimatorSet connectedAnimatorSet;
        ValueAnimator callingAnimator, revealAnimator, badConnectionAnimator;
        GradientState state;
        int clipCx, clipCy, alphaGreen, alphaBlueGreen, alphaBlueViolet, alphaOrangeRed;
        float clipRadius;
        boolean showClip, allowAnimations = true, attached, isPaused;
        // METHODS
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        Layout ordinary = new Layout();
        ordinary.switchToCalling();
        check(ordinary.callingAnimator.starts == 0 && ordinary.defaultAnimatorSet.starts == 0,
              "Constructing a call window must not start infinite animators");
        ordinary.onAttachedToWindow();
        check(ordinary.callingAnimator.starts == 1, "First real attachment starts calling animation");
        ordinary.switchToCallConnected(100, 100, true);
        ValueAnimator.lastCreated.complete();
        check(!ordinary.showClip && !ordinary.backgroundProvider.revealing, "Finish ordinary reveal");
        check(ordinary.defaultAnimatorSet.starts == 2 && ordinary.connectedAnimatorSet != null
              && ordinary.connectedAnimatorSet.starts == 1,
              "Normal completion starts the connected background once");

        Layout detached = new Layout();
        detached.switchToCalling();
        detached.onAttachedToWindow();
        detached.switchToCallConnected(100, 100, true);
        ValueAnimator reveal = ValueAnimator.lastCreated;
        check(reveal.running && detached.showClip, "Reveal must be active before detach");
        detached.onDetachedFromWindow();
        reveal.complete();
        check(detached.defaultAnimatorSet.starts == 1 && detached.connectedAnimatorSet == null,
              "A detached reveal must not restart either infinite animator");
        check(!reveal.running && reveal.update == null && reveal.listeners.isEmpty(),
              "Detach must release the reveal's callbacks");
        check(!detached.showClip && !detached.backgroundProvider.revealing, "Detach must clear clipping");

        detached.showToBadConnection();
        detached.hideBadConnection();
        check(detached.connectedAnimatorSet == null && detached.badConnectionAnimator == null,
              "Detached bad-connection callbacks must not start a new infinite animator or fade");
        detached.onAttachedToWindow();
        check(detached.defaultAnimatorSet.starts == 2 && detached.connectedAnimatorSet != null
              && detached.connectedAnimatorSet.starts == 1,
              "System PiP reattachment resumes the connected background exactly once");

        detached.showToBadConnection();
        ValueAnimator bad = detached.badConnectionAnimator;
        detached.hideBadConnection();
        check(bad.update == null && !bad.running, "Recovery must cancel the obsolete warning fade");
        ValueAnimator recovery = detached.badConnectionAnimator;
        detached.onDetachedFromWindow();
        check(recovery.update == null && !recovery.running && detached.badConnectionAnimator == null,
              "Detach must release a running bad-connection fade");
        detached.onAttachedToWindow();
        check(detached.defaultAnimatorSet.starts == 3 && detached.connectedAnimatorSet.starts == 2,
              "The same window may return from system PiP repeatedly");

        Layout instant = new Layout();
        instant.switchToCallConnected(100, 100, false);
        check(!instant.showClip && instant.connectedAnimatorSet == null && instant.defaultAnimatorSet.starts == 0,
              "Connecting before initial attach settles without starting animators");
        instant.onAttachedToWindow();
        check(instant.defaultAnimatorSet.starts == 1 && instant.connectedAnimatorSet.starts == 1,
              "Initial attachment starts the already-connected state exactly once");

        Layout lite = new Layout();
        lite.allowAnimations = false;
        lite.switchToCalling();
        lite.onAttachedToWindow();
        lite.switchToCallConnected(100, 100, false);
        check(lite.defaultAnimatorSet.starts == 0 && lite.connectedAnimatorSet.starts == 0,
              "LiteMode must not start repeating animations on initial attach");
        lite.showToBadConnection();
        check(lite.alphaOrangeRed == 255 && lite.badConnectionAnimator == null,
              "LiteMode must immediately show a bad connection without starting a fade");
        lite.hideBadConnection();
        check(lite.alphaOrangeRed == 0 && lite.badConnectionAnimator == null,
              "LiteMode must immediately clear a bad connection without starting a fade");
        lite.onDetachedFromWindow();
        lite.onAttachedToWindow();
        check(lite.defaultAnimatorSet.starts == 0 && lite.connectedAnimatorSet.starts == 0,
              "LiteMode must not start repeating animations on PiP reattach");
    }
}
"""


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'JDK required')
class VoipRevealLifecycleTest(unittest.TestCase):
    def test_detaching_during_connect_reveal_does_not_restart_the_call_background(self):
        source = GRADIENT.read_text(encoding='utf-8')
        methods = '\n'.join(java_block(source, signature) for signature in (
            'protected void onDetachedFromWindow()',
            'public void switchToCallConnected(int x, int y, boolean animated)',
            'public boolean isConnectedCalled()',
            'public void switchToCalling()',
            'private void switchToConnectedAnimator()',
            'public void showToBadConnection()',
            'public void hideBadConnection()',
            'protected void onAttachedToWindow()',
            'private void cancelBadConnectionAnimator()',
        ) if signature in source)
        with tempfile.TemporaryDirectory() as work:
            java = Path(work) / 'VoipRevealLifecycleTest.java'
            java.write_text(HARNESS.replace('// METHODS', methods), encoding='utf-8')
            subprocess.run(['javac', '-encoding', 'UTF-8', '-d', work, str(java)], check=True)
            subprocess.run(['java', '-cp', work, 'VoipRevealLifecycleTest'], check=True)
