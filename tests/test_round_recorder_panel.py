"""Opt-in recorder UI keeps native commands, gestures and stable camera/layout bounds."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
C = ROOT / "org/telegram/ui/Components"
BASE = (C / "InstantCameraViewBase.java").read_text()
HOST = (C / "ChatActivityEnterView.java").read_text()
PANEL = (C / "RoundRecorderPanel.java").read_text()


def test_explicit_opt_in_and_native_ui_fallback():
    flags = (ROOT / "app/exteraless/features/BuiltInFeatures.java").read_text()
    settings = (ROOT / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    assert "bool(ROUND_RECORDER_PANEL, false)" in java_block(flags, "public static boolean roundRecorderPanel()")
    assert 'toggle("roundRecorderPanel"' in settings
    assert "BuiltInFeatures::roundRecorderPanel" in settings
    snap = java_block(BASE, "protected final void snapshotRecorderPanel()")
    assert "BuiltInFeatures.roundRecorderPanel()" in snap
    for filename in ("InstantCameraView.java", "InstantCameraView2.java"):
        source = (C / filename).read_text()
        assert "if (!fromPaused) snapshotRecorderPanel()" in source
        assert "configureRecorderPanelControls(buttonsLayout, switchCameraButton, flashButton" in source
        assert "recorderPanelPreviewSize(" in source
    sync = java_block(BASE, "private boolean syncRecorderPanel()")
    assert sync.index("if (use != recorderPanelActive)") < sync.index("new RoundRecorderPanel")
    assert "recorderPanelSession && getVisibility() == VISIBLE" in sync
    assert "recorderHost.canDisplayRoundRecorderPanel()" in sync
    assert "dp(320)" in sync and "dp(510)" in sync
    eligibility = java_block(HOST, "public boolean canDisplayRoundRecorderPanel()")
    assert "recordingAudioVideo && isInVideoMode()" in eligibility
    assert "!isStories" in eligibility and "!dictHold()" in eligibility
    assert "recordedAudioPanel.getVisibility() != VISIBLE" in eligibility


def test_recording_uses_same_actual_actions_and_preserves_input_gesture():
    assert "recordCircle.setLockTranslation(y) == 2" in HOST
    assert "startLockTransition()" in HOST
    send = java_block(HOST, "private void sendLockedVideoRecording()")
    assert "AlertsCreator.ensurePaidMessageConfirmation" in send
    assert "NekoConfig.confirmAVMessage.Bool() ? 3 : 1" in send
    assert "delegate.needStartRecordVideo" in send
    assert "voiceOnce ? 0x7FFFFFFF : 0" in send
    assert HOST.count("sendLockedVideoRecording();") == 2
    panel_send = java_block(HOST, "public void sendRoundRecorderPanel()")
    assert "if (!canSendRoundRecorderPanel()) return;" in panel_send
    assert "slideText.setEnabled(false)" in panel_send
    assert "slideText.isEnabled()" in java_block(HOST, "public boolean canSendRoundRecorderPanel()")
    assert "slideText.onCancelButtonPressed()" in java_block(HOST, "public void cancelRoundRecorderPanel()")
    assert "delegate.toggleVideoRecordingPause()" in java_block(HOST, "public void pauseRoundRecorderPanel()")
    assert "toggleDraftVoiceOnce" in java_block(HOST, "public void toggleRoundRecorderOnce()")
    for action in ("cancelRoundRecorderPanel", "pauseRoundRecorderPanel", "sendRoundRecorderPanel"):
        assert "host."+action+"()" in PANEL
    assert "setClickable(true)" in PANEL
    # Native timer drawing (typing/limit checks) is retained underneath the new surface.
    chat = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
    assert "if (showRound && !instantCameraView.isRecorderPanelActive())" in chat
    assert "if (showRound && instantCameraView.isRecorderPanelActive())" in chat
    assert "chatActivityEnterView.isRecordCircleOrControlsView(child)" in chat


def test_same_native_camera_controls_are_restored_and_fade_is_lifecycle_safe():
    bind = java_block(PANEL, "void bind(")
    assert "controls.removeView(camera)" in bind
    assert "cameraRow.addView(camera" in bind
    assert "oldZoomParent.removeView(zoom)" in bind
    assert "zoom.setEmbeddedRecorderPanel(true)" in bind
    unbind = java_block(PANEL, "void unbind()")
    assert "oldButtons.addView(switchCamera, 0, switchParams)" in unbind
    assert "oldButtons.addView(flash, 1, flashParams)" in unbind
    assert "oldZoomParent.addView(zoom" in unbind
    assert "zoom.setEmbeddedRecorderPanel(false)" in unbind
    assert "setClipChildren(recorderOldClipChildren)" in BASE
    sync = java_block(BASE, "private boolean syncRecorderPanel()")
    assert "recorderPanelExit != exit || recorderPanelActive" in sync
    assert "MaterialMotion.enabled()" in sync and "MaterialMotion.duration(160)" in sync
    assert "cancelRecorderPanelExit()" in java_block(BASE, "protected void onDetachedFromWindow()")
    # Retain exactly one anchored send slot through the full native lock morph.
    update = java_block(PANEL, "void update(float alpha)")
    assert "host.roundRecorderLockProgress()" in update
    assert "cameraGlyph.setAlpha(1f-t)" in update and "sendGlyph.setAlpha(t)" in update
    assert "setLayoutParams" not in update and "send.setTranslation" not in update
    assert "send.setEnabled(locked && host.canSendRoundRecorderPanel())" in update
    assert "MaterialMotion.enabled()" in update
    assert "host.roundRecorderTimerText(ms)" in update
    assert "session.setZoom(zoomProgress)" in java_block((C / "InstantCameraView2.java").read_text(), "private void setRecorderPanelZoom(")


def test_preview_geometry_and_lock_morph_probe(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    geometry = java_block(BASE, "protected final int recorderPanelPreviewSize(") + java_block(BASE, "protected final float recorderPanelPreviewOffset(")
    geometry = geometry.replace("org.telegram.messenger.AndroidUtilities.", "AndroidUtilities.")
    lock = java_block(HOST, "public float roundRecorderLockProgress()")
    src = tmp_path / "RecorderPanelProbe.java"
    src.write_text("""
class RecorderPanelProbe {
    static float density=1;
    static class AndroidUtilities { static int dp(float v) { return (int)Math.ceil(v*density); } }
    static class RoundRecorderPanel { static final int HEIGHT=140; }
    int recorderBottomInset, width, height, padding;
    boolean bound, locked;
    float snapAnimationProgress;
    class SlideText { float cancelToProgress; }
    SlideText slideText=new SlideText();
    boolean isRecordLocked(){return locked;}
    boolean hasRecorderPanelControls(){return bound;}
    int getMeasuredHeight(){return height;}
    int getPaddingBottom(){return padding;}
""" + geometry + lock + """
    public static void main(String[] args) {
        RecorderPanelProbe p=new RecorderPanelProbe();
        for(float d:new float[]{1,1.5f,2,2.625f,3,3.5f,4}) {
            density=d;
            for(int w=320;w<=900;w+=11) for(int h=510;h<=1100;h+=17) {
                for(int inset:new int[]{0,16,24,48}) {
                    p.width=AndroidUtilities.dp(w); p.height=AndroidUtilities.dp(h+inset);
                    p.recorderBottomInset=AndroidUtilities.dp(inset);
                    p.padding=AndroidUtilities.dp(inset+64);
                    p.bound=false;
                    int nativeSize=AndroidUtilities.dp(w);
                    if(p.recorderPanelPreviewSize(nativeSize,p.width,p.height)!=nativeSize || p.recorderPanelPreviewOffset(nativeSize)!=0) throw new Error("old layout changed");
                    p.bound=true;
                    int size=p.recorderPanelPreviewSize(nativeSize,p.width,p.height);
                    for(int extra:new int[]{0,AndroidUtilities.dp(28)}) {
                        float cameraSize=size+extra;
                        float cy=(p.height-p.padding)/2f+p.recorderPanelPreviewOffset((int)cameraSize);
                        float bottom=cy+cameraSize/2f;
                        float panelTop=p.height-p.recorderBottomInset-AndroidUtilities.dp(140);
                        if(cameraSize>p.width+1 || bottom>panelTop-AndroidUtilities.dp(14)+1 || cy-cameraSize/2f<0) throw new Error("overlap");
                    }
                }
            }
        }
        p.locked=false;p.snapAnimationProgress=.5f;p.slideText.cancelToProgress=.7f;
        if(p.roundRecorderLockProgress()!=0) throw new Error("unlock");
        p.locked=true;
        float prev=0;
        for(int i=0;i<=1000;i++){
            p.snapAnimationProgress=(i/1000f)*(i/1000f);p.slideText.cancelToProgress=i/1000f;
            float k=p.roundRecorderLockProgress();
            if(k<prev||k<0||k>1)throw new Error("nonmonotone");
            prev=k;
        }
        if(prev!=1)throw new Error("did not finish");
    }
}
""")
    subprocess.run([javac, "-d", str(tmp_path), str(src)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "RecorderPanelProbe"], check=True, timeout=30)
