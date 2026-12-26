"""Exercise actual VoIP video/audio paint transitions against stale animation completion."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
PROVIDER = ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/Components/voip/VoIPBackgroundProvider.java'

HARNESS = r"""
import java.util.ArrayList;
import java.util.function.Consumer;

public final class VideoFadeLifecycleTest {
    static class Animator {}
    static class AnimatorListenerAdapter { public void onAnimationEnd(Animator animation) {} }
    static class LinearInterpolator {}
    static class ValueAnimator extends Animator {
        final ArrayList<AnimatorListenerAdapter> listeners = new ArrayList<>();
        final ArrayList<Consumer<ValueAnimator>> updates = new ArrayList<>();
        static final ArrayList<ValueAnimator> running = new ArrayList<>();
        float value, end;
        static ValueAnimator ofFloat(float start, float end) { ValueAnimator a = new ValueAnimator(); a.value = start; a.end = end; return a; }
        void addUpdateListener(Consumer<ValueAnimator> f) { updates.add(f); }
        void addListener(AnimatorListenerAdapter f) { listeners.add(f); }
        void removeAllUpdateListeners() { updates.clear(); }
        void removeAllListeners() { listeners.clear(); }
        void setInterpolator(LinearInterpolator v) {}
        void setStartDelay(int delay) {}
        void setDuration(int duration) {}
        float getAnimatedValue() { return value; }
        void start() { running.add(this); }
        void cancel() { complete(); }
        void complete() { if (!running.remove(this)) return; value = end; for (Consumer<ValueAnimator> f : updates) f.accept(this); for (AnimatorListenerAdapter f : listeners) f.onAnimationEnd(this); }
        static void completeAll() { while (!running.isEmpty()) running.get(0).complete(); }
    }
    static class Paint { int alpha; void setAlpha(int value) { alpha = value; } }
    static class Shader { final Paint paint = new Paint(); }
    static class VoIPBackgroundProvider {
        public static final int DARK_LIGHT_DEFAULT_ALPHA = 35;
        final Paint darkPaint = new Paint(), darkVideoPaint = new Paint(), whiteVideoPaint = new Paint();
        final Shader darkShaderTools = new Shader(), lightShaderTools = new Shader();
        boolean hasVideo, requestedHasVideo;
        ValueAnimator videoFadeOut, audioFadeIn;
        void invalidateViews() {}
        // PRODUCTION
    }
    static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static void main(String[] args) {
        VoIPBackgroundProvider p = new VoIPBackgroundProvider();
        p.setHasVideo(true, true);
        p.setHasVideo(false, true);
        check(ValueAnimator.running.size() > 0, "Video to audio starts a fade");
        p.setHasVideo(false, true);
        p.setHasVideo(true, true);
        ValueAnimator.completeAll();
        check(p.hasVideo, "Old video-to-audio completion must not undo new video mode");
        check(p.darkVideoPaint.alpha == (int) (255 * 0.4f), "Cancel restores video paint alpha");
        p.setHasVideo(false, true);
        ValueAnimator.running.get(0).complete();
        check(!p.hasVideo && ValueAnimator.running.size() == 1, "Normal fade switches to audio paints");
        p.cancelVideoTransition();
        check(ValueAnimator.running.isEmpty() && p.lightShaderTools.paint.alpha == 255, "Detach settles and cancels second fade");
        p.setHasVideo(true, false);
        p.setHasVideo(false, false);
        check(!p.hasVideo && ValueAnimator.running.isEmpty(), "Hidden call window updates without animation");
    }
}
"""

@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'JDK required')
class VoipVideoFadeLifecycleTest(unittest.TestCase):
    def test_video_fade_cannot_overwrite_newer_video_state_or_outlive_window(self):
        source = PROVIDER.read_text(encoding='utf-8')
        if 'public void setHasVideo(boolean hasVideo, boolean animated)' in source:
            signatures = ('public void setHasVideo(boolean hasVideo, boolean animated)', 'public void cancelVideoTransition()', 'private void resetVideoTransitionPaints()')
            methods = '\n'.join(java_block(source, signature) for signature in signatures)
        else:
            methods = java_block(source, 'public void setHasVideo(boolean hasVideo)')
            methods += '\nvoid setHasVideo(boolean hasVideo, boolean animated) { setHasVideo(hasVideo); }\nvoid cancelVideoTransition() {}'
        with tempfile.TemporaryDirectory() as work:
            java = Path(work) / 'VideoFadeLifecycleTest.java'
            java.write_text(HARNESS.replace('// PRODUCTION', methods), encoding='utf-8')
            subprocess.run(['javac', '-encoding', 'UTF-8', '-d', work, str(java)], check=True)
            subprocess.run(['java', '-cp', work, 'VideoFadeLifecycleTest'], check=True)
