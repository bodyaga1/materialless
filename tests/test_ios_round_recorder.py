"""Contract and JVM probes for the opt-in Android port of the iOS recorder."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
J = ROOT / "TMessagesProj/src/main/java"
C = J / "org/telegram/ui/Components"
SESSION = (J / "org/telegram/utils/recorder/round/RoundVideoSession.java").read_text()
BASE = (C / "InstantCameraViewBase.java").read_text()
V2 = (C / "InstantCameraView2.java").read_text()
LEGACY = (C / "InstantCameraView.java").read_text()
PANEL = (C / "RoundRecorderPanel.java").read_text()
STYLE = J / "app/exteraless/camera/RoundRecorderStyle.java"


def test_ios_style_runtime_and_segment_recovery_gate(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    # Compile the actual small common gesture/recovery policy used by both cameras.
    test = tmp_path / "IosRoundProbe.java"
    test.write_text("""
import app.exteraless.camera.RoundRecorderStyle;
public class IosRoundProbe {
    static void yes(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) {
        yes(RoundRecorderStyle.normalize(0) == 0);
        yes(RoundRecorderStyle.normalize(1) == 1);
        yes(RoundRecorderStyle.normalize(-1) == 0);
        yes(RoundRecorderStyle.normalize(2) == 0);
        yes(RoundRecorderStyle.keepZoom(499, false));
        yes(RoundRecorderStyle.keepZoom(500, false));
        yes(!RoundRecorderStyle.keepZoom(501, false));
        yes(!RoundRecorderStyle.keepZoom(100, true));
        yes(!RoundRecorderStyle.keepZoom(-1, false));
        yes(RoundRecorderStyle.relativeZoom(2, 1.5f, 1, 4) == 3);
        yes(RoundRecorderStyle.relativeZoom(2, 3, 1, 4) == 4);
        yes(RoundRecorderStyle.relativeZoom(2, 0.1f, 1, 4) == 1);
        yes(RoundRecorderStyle.relativeZoom(2, Float.NaN, 1, 4) == 2);
        yes(RoundRecorderStyle.insideCircle(20, 20, 40, 40));
        yes(!RoundRecorderStyle.insideCircle(1, 1, 40, 40));
        yes(!RoundRecorderStyle.insideCircle(0, 0, 0, 0));
        yes(RoundRecorderStyle.canRestoreSegment(true, 1000, true));
        yes(!RoundRecorderStyle.canRestoreSegment(false, 1000, true));
        yes(!RoundRecorderStyle.canRestoreSegment(true, 0, true));
        yes(!RoundRecorderStyle.canRestoreSegment(true, 1000, false));
    }
}
""")
    subprocess.run([javac, "-d", str(tmp_path), str(STYLE), str(test)], check=True)
    subprocess.run([java, "-cp", str(tmp_path), "IosRoundProbe"], check=True)


def test_ios_mode_entry_snapshot_and_geometry():
    prefs = (J / "app/exteraless/features/BuiltInFeatures.java").read_text()
    settings = (J / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    assert "bool(ROUND_RECORDER_PANEL, false)" in prefs
    assert "roundRecorderStyle()" in prefs
    assert 'link("roundRecorderStyle"' in settings
    choose = java_block(settings, "private void chooseRoundRecorderStyle(")
    assert "setInt(app.exteraless.camera.RoundRecorderStyle.KEY" in choose
    assert "setBool(BuiltInFeatures.ROUND_RECORDER_PANEL, true)" in choose
    snapshot = java_block(BASE, "protected final void snapshotRecorderPanel(")
    assert "recorderIosStyle = recorderPanelSession" in snapshot
    assert "recorderIosPanelPresented = false" in snapshot
    assert "recorderIosPanelPresented = true" in java_block(BASE, "private boolean syncRecorderPanel(")
    for source in (V2, LEGACY):
        assert "snapshotRecorderPanel()" in source
        assert "configureRecorderGlass(factory, colorProvider)" in source
        assert "recorderShapeValue()" in source
        assert "RoundRecorderStyle.keepZoom(" in source
    assert "zentibaVisual.selected()" in java_block(BASE, "protected final int recorderShapeValue(")
    assert "LocalRoundVideoShape.selected()" in java_block(BASE, "protected final int recorderShapeValue(")
    for method in ("protected final int recorderPanelPreviewSize(", "protected final float recorderPanelPreviewOffset("):
        assert "!hasRecorderPanelControls() && !recorderIosPanelPresented" in java_block(BASE, method)
    assert "getCameraRect()" in V2 and "getCameraRect()" in LEGACY


def test_recovery_after_prepared_writer_only_and_cancel_watchdog():
    handle = java_block(SESSION, "private void handleCameraError(")
    assert "if (!restoreInterruptedResume)" in handle
    assert "state == State.STARTING, recordedDurationMs, currentWriter != null" in handle
    assert "currentWriter.getDurationMs() > 0" in handle
    assert "restoringFailedSegment = true" in handle
    assert handle.index("setState(State.PAUSING)") < handle.index("cameraController.stopSegment()")
    assert "finish(" not in handle
    state = java_block(SESSION, "private void setState(")
    assert "if (newState != State.STARTING) mainHandler.removeCallbacks(segmentStartWatchdog)" in state
    assert "setState(State.RELEASED)" in java_block(SESSION, "public boolean cancel(")
    assert "cancel();" in java_block(SESSION, "public void release(")
    stop = java_block(SESSION, "private void handleRecordingStopped(")
    assert stop.index("if (cancelAfterCameraStops)") < stop.index("createPreviewSnapshot()")
    assert ".setRestoreInterruptedResume(usesIosRecorderStyle())" in V2
    assert "onResumeRecovered()" in V2 and "pendingSend" in V2


def test_preview_mute_is_local_only_and_native_send_and_glass_are_preserved():
    assert "session.finish(usesIosRecorderStyle() || !muted)" in V2
    assert "videoEditedInfo != null && !usesIosRecorderStyle()" in V2
    assert "delegate.sendMedia(" in java_block(V2, "private void completeSend(")
    assert "delegate.sendLongRoundMedia(" in java_block(V2, "private void completeSend(")
    assert "glassFactory.create(view, glassColors)" in java_block(PANEL, "private Drawable glassFor(")
    assert "releaseGlassSubscriptions()" in java_block(PANEL, "void unbind(")
    factory = (C / "blur3/BlurredBackgroundDrawableViewFactory.java").read_text()
    unsub = java_block(factory, "public void unsubscribe(View view, BlurredBackgroundDrawable drawable)")
    assert "engine.unregisterDrawable(drawable)" in unsub
    assert "linkedViews.remove(view)" in unsub and "linkedDrawables.remove(drawable)" in unsub


def test_ios_native_trim_preview_controls_keep_original_delegate_and_touch_targets():
    host = (C / "ChatActivityEnterView.java").read_text()
    timeline = (C / "VideoTimelineView.java").read_text()
    assert "recorderHost.setRoundRecorderIosSession(recorderIosStyle)" in BASE
    active = java_block(host, "private boolean isIosRoundPreviewControlsActive(")
    assert "roundRecorderIosSession && !roundRecorderPanelActive && isRoundRecorderPreviewReady()" in active
    draw = java_block(host, "private void drawIosRoundPreviewControls(")
    assert "textFieldContainer.getMeasuredHeight()" in draw
    assert "pauseRect.setEmpty()" in draw
    assert "onceRect.setEmpty()" in draw
    assert "drawFloatPill(canvas, pauseRect, dp(20)" in draw
    assert "drawFloatPill(canvas, onceRect, dp(20)" in draw
    assert "videoTimelineView.setIosRecorderPreview(roundRecorderIosSession)" in host
    assert "delegate.needChangeVideoPreviewState(2, progress)" in host
    assert "delegate.toggleVideoRecordingPause()" in host
    assert "iosRecorderPreview ? AndroidUtilities.dp(36)" in timeline
    assert "public boolean onTouchEvent(MotionEvent event)" in timeline
