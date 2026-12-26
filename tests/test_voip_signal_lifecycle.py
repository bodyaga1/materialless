"""Exercise the actual delayed VoIP signal-bar delivery with a controlled UI queue."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
FRAGMENT = ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/VoIPFragment.java'

HARNESS = r"""
import java.util.ArrayList;

public final class VoipSignalLifecycleTest {
    static final class VoIPService {
        static final int STATE_ESTABLISHED = 1, STATE_RECONNECTING = 2;
    }
    static final class AndroidUtilities {
        static final ArrayList<Runnable> queue = new ArrayList<>();
        static void runOnUIThread(Runnable action, long delay) {
            check(delay == 400 || delay == 10000, "Preserve signal-quality and inactivity delays");
            queue.add(action);
        }
        static void runOnUIThread(Runnable action) { queue.add(action); }
        static void cancelRunOnUIThread(Runnable action) { queue.remove(action); }
        static void runPending() {
            ArrayList<Runnable> pending = new ArrayList<>(queue);
            queue.clear();
            pending.forEach(Runnable::run);
        }
    }
    static final class Status {
        boolean attached = true, bad;
        int bars, updates;
        boolean isAttachedToWindow() { return attached; }
        void setSignalBarCount(int count) { bars = count; updates++; }
        void showBadConnection(boolean value, boolean animated) { bad = value; }
    }
    static final class Gradient {
        boolean attached = true, connected = true, bad;
        int changes, pauses;
        void pause() { pauses++; }
        boolean isAttachedToWindow() { return attached; }
        boolean isConnectedCalled() { return connected; }
        void showToBadConnection() { bad = true; changes++; }
        void hideBadConnection() { bad = false; changes++; }
    }
    static final class Photo {
        boolean attached = true;
        int mutes;
        boolean isAttachedToWindow() { return attached; }
        void setMute(boolean mute, boolean animated) { mutes++; }
    }
    static final class Provider { void cancelVideoTransition() {} }
    static final class Fragment {
        boolean isFinished, switchingToPip, windowViewSkipRender;
        int currentState = VoIPService.STATE_ESTABLISHED;
        final Status statusTextView = new Status();
        final Gradient gradientLayout = new Gradient();
        final Photo callingUserPhotoViewMini = new Photo();
        final Provider backgroundProvider = new Provider();
        // PRODUCTION
    }
    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        Fragment preAttached = new Fragment();
        preAttached.statusTextView.attached = false;
        preAttached.gradientLayout.attached = false;
        preAttached.callingUserPhotoViewMini.attached = false;
        preAttached.onSignalBarsCountChanged(1);
        preAttached.scheduleBackgroundAnimationPause();
        check(AndroidUtilities.queue.isEmpty(), "Pre-attach updates must wait for actual attachment");
        AndroidUtilities.runOnUIThread(preAttached.afterCallWindowAttach);
        preAttached.statusTextView.attached = true;
        preAttached.gradientLayout.attached = true;
        preAttached.callingUserPhotoViewMini.attached = true;
        AndroidUtilities.runPending();
        check(AndroidUtilities.queue.size() == 2, "Attach kick schedules both deferred signal and background pause");
        preAttached.cancelCallViewCallbacks();
        check(AndroidUtilities.queue.isEmpty(), "Detach cancels both timers");
        AndroidUtilities.runOnUIThread(preAttached.afterCallWindowAttach);
        preAttached.cancelCallViewCallbacks();
        check(AndroidUtilities.queue.isEmpty(), "Detach cancels a pending attach kick too");
        AndroidUtilities.runOnUIThread(preAttached.afterCallWindowAttach);
        AndroidUtilities.runPending();
        AndroidUtilities.runPending();
        check(preAttached.statusTextView.bars == 1 && preAttached.gradientLayout.pauses == 1,
              "Returning from PiP restores last signal and inactivity pause");
        preAttached.scheduleBackgroundAnimationPause();
        preAttached.gradientLayout.attached = false;
        AndroidUtilities.runPending();
        check(preAttached.gradientLayout.pauses == 1, "Queued inactivity callback must not touch detached background");

        Fragment fragment = new Fragment();
        fragment.onSignalBarsCountChanged(1);
        fragment.statusTextView.attached = false;
        fragment.gradientLayout.attached = false;
        AndroidUtilities.runPending();
        check(fragment.statusTextView.updates == 0 && fragment.gradientLayout.changes == 0,
              "A queued signal update must not touch detached call views");

        fragment.statusTextView.attached = true;
        fragment.gradientLayout.attached = true;
        fragment.scheduleSignalBarsUpdate();
        AndroidUtilities.runPending();
        check(fragment.statusTextView.bars == 1 && fragment.gradientLayout.bad,
              "Reattachment can apply the last signal quality");

        fragment.onSignalBarsCountChanged(2);
        fragment.onSignalBarsCountChanged(4);
        check(AndroidUtilities.queue.size() == 1, "Coalesce delayed signal changes");
        AndroidUtilities.runPending();
        check(fragment.statusTextView.bars == 4 && !fragment.gradientLayout.bad,
              "Only the latest signal count reaches the view");

        fragment.onSignalBarsCountChanged(1);
        fragment.cancelSignalBarsUpdate();
        check(AndroidUtilities.queue.isEmpty(), "Window detach or destroy cancels the queued update");
        fragment.windowViewSkipRender = true;
        fragment.onSignalBarsCountChanged(2);
        check(AndroidUtilities.queue.isEmpty(), "System PiP must not schedule hidden call-view work");
        fragment.windowViewSkipRender = false;
        fragment.scheduleSignalBarsUpdate();
        AndroidUtilities.runPending();
        check(fragment.statusTextView.bars == 2, "Returning from PiP updates the latest signal count");

        fragment.isFinished = true;
        fragment.onSignalBarsCountChanged(1);
        check(AndroidUtilities.queue.isEmpty(), "Destroyed call screens must not schedule UI work");
    }
}
"""


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'JDK required')
class VoipSignalLifecycleTest(unittest.TestCase):
    def test_delayed_signal_delivery_is_scoped_to_the_live_call_view(self):
        source = FRAGMENT.read_text(encoding='utf-8')
        start = source.index('    private boolean signalBarWasReceived;')
        end = source.index('    @Override\n    public void onSignalBarsCountChanged', start)
        start_callbacks = source.index('    private final Runnable stopAnimatingBgRunnable')
        end_callbacks = source.index('    private boolean lockOnScreen;', start_callbacks)
        methods = source[start_callbacks:end_callbacks] + '\n' + source[start:end] + '\n' + java_block(source, 'public void onSignalBarsCountChanged(int count)')
        # Permit the old source to compile and fail the behavioral assertion,
        # rather than failing merely because it has no reusable lifecycle helpers.
        if 'private void cancelSignalBarsUpdate()' not in methods:
            methods += '\nprivate void cancelSignalBarsUpdate() {}\nprivate void scheduleSignalBarsUpdate() {}'
        with tempfile.TemporaryDirectory() as work:
            java = Path(work) / 'VoipSignalLifecycleTest.java'
            java.write_text(HARNESS.replace('// PRODUCTION', methods), encoding='utf-8')
            subprocess.run(['javac', '-encoding', 'UTF-8', '-d', work, str(java)], check=True)
            subprocess.run(['java', '-cp', work, 'VoipSignalLifecycleTest'], check=True)
        self.assertIn('cancelCallViewCallbacks();', java_block(source, 'private void destroy()'))
        self.assertIn('fragment.cancelCallViewCallbacks();', java_block(source, 'protected void onDetachedFromWindow()'))
        self.assertIn('fragment.afterCallWindowAttach', java_block(source, 'protected void onAttachedToWindow()'))
        self.assertIn('cancelCallViewCallbacks();', java_block(source, 'public void enterSystemPip('))
        pip = java_block(source, 'public void switchToPip()')
        self.assertLess(pip.index('if (VoIPPiPView.getInstance() == null)'), pip.index('isFinished = true;'))
        self.assertLess(pip.index('if (VoIPPiPView.getInstance() == null)'), pip.index('cancelCallViewCallbacks();'))
        self.assertIn('scheduleSignalBarsUpdate();', java_block(source, 'private void updateViewState()'))
