"""Regression probes for the actual composer visibility and recorder zoom lifecycle."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
C = ROOT / "org/telegram/ui/Components"
ENTER = (C / "ChatActivityEnterView.java").read_text()
PLATE = (ROOT / "app/exteraless/appearance/InputPlate.java").read_text()
SLIDER = (ROOT / "app/exteraless/camera/InstantCameraZoomSlider.java").read_text()
BASE = (C / "InstantCameraViewBase.java").read_text()


def run_java(tmp_path, source):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    f = tmp_path / "Lifecycle.java"
    f.write_text(source)
    subprocess.run(["javac", str(f)], check=True, timeout=30)
    subprocess.run(["java", "-cp", str(tmp_path), "Lifecycle"], check=True, timeout=30)


def test_attachment_survives_fragment_pause_and_stale_native_geometry(tmp_path):
    show = java_block(ENTER, "public boolean canShowPlateAction()")
    run_java(tmp_path, f"""
    class Lifecycle {{
        boolean destroyed, isPaused, richDraftActive;
        float dictationButtonsHidden;
        Object audioToSend, videoToSendMessageObject;
        static int VISIBLE=0;
        static class View {{int getVisibility(){{return VISIBLE;}}}}
        View botWebViewButton;
        {show}
        void check(boolean expected){{if(canShowPlateAction()!=expected)throw new AssertionError();}}
        public static void main(String[] args){{
            Lifecycle v=new Lifecycle();
            v.check(true);v.isPaused=true;v.check(true);v.isPaused=false;v.check(true);
            v.richDraftActive=true;v.check(false);v.richDraftActive=false;v.check(true);
            v.dictationButtonsHidden=.5f;v.check(false);v.dictationButtonsHidden=0;v.check(true);
            v.audioToSend=new Object();v.check(false);v.audioToSend=null;v.check(true);
            v.videoToSendMessageObject=new Object();v.check(false);v.videoToSendMessageObject=null;
            v.botWebViewButton=new View();v.check(false);v.botWebViewButton=null;v.check(true);
            v.destroyed=true;v.check(false);
        }}
    }}
    """)
    resume = java_block(ENTER, "public void onResume()")
    assert resume.index("isPaused = false;") < resume.index("InputPlate.place(this)")
    callback = java_block(ENTER, "public void onPrimary(app.exteraless.components.ComposerActionState.Action action)")
    assert "if (isPaused || !canShowPlateAction() || recordingAudioVideo) return;" in callback
    place = java_block(PLATE, "public static void place(ChatActivityEnterView view)")
    assert "att.getWidth() <= 0 || att.getHeight() <= 0" in place
    assert "rowCenter(view, useEmojiAnchor ? emo : att, s)" in place
    assert "if (!editAttachment && att.getWidth() <= 0)" not in place
    assert "showAction || handingOff || st.trashHandoffStyled" in place
    assert "action.setAlpha(progress)" in place and "action.setScaleX(progress)" in place
    assert "(!handingOff || trashHandoff > 0f)" in place


def test_zoom_does_not_reappear_from_late_open_or_bind_animation(tmp_path):
    visibility = java_block(SLIDER, "public void setRecorderControlsVisible(boolean visible)")
    appear = java_block(SLIDER, "private void applyAppearProgress()")
    alpha = java_block(SLIDER, "public void setOpenAlpha(float value)")
    run_java(tmp_path, f"""
    class Lifecycle {{
        boolean recorderControlsVisible=true;
        float appearProgress=1f,openAlpha=1f,alpha=1f;
        int cancelled;
        static final int IMPORTANT_FOR_ACCESSIBILITY_AUTO=0,IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS=4;
        void cancelZoomInput(){{cancelled++;}}
        void setImportantForAccessibility(int value){{}}
        void setAlpha(float value){{alpha=value;}}
        void setScaleX(float scale){{}} void setScaleY(float scale){{}}
        {visibility}
        {appear}
        {alpha}
        void check(float a){{if(Math.abs(alpha-a)>.001f)throw new AssertionError(alpha+" != "+a);}}
        public static void main(String[] args){{
            Lifecycle v=new Lifecycle();
            v.check(1);v.setRecorderControlsVisible(false);v.check(0);
            v.setOpenAlpha(.6f);v.check(0);
            v.appearProgress=.8f;v.applyAppearProgress();v.check(0);
            v.setOpenAlpha(1f);v.check(0);
            v.setRecorderControlsVisible(true);v.check(.8f);
            v.setOpenAlpha(.5f);v.check(.4f);
            v.setRecorderControlsVisible(false);v.check(0);
            if(v.cancelled!=2)throw new AssertionError();
        }}
    }}
    """)
    assert "!recorderControlsVisible" in java_block(SLIDER, "public boolean onTouchEvent(MotionEvent event)")
    close = java_block(BASE, "public final void prepareRecorderSendTransition()")
    assert "recorderCameraClosing = true" in close
    assert "hideZentibaZoom()" in close
    assert "recorderZoom.setRecorderControlsVisible(false)" in close
    assert "recorderPanel.setZoomControlsVisible(false)" in close
    transition = java_block(BASE, "protected final void dispatchAnimationState(boolean open, boolean fromPaused)")
    assert "recorderZoom.setRecorderControlsVisible(true)" in transition
    assert "prepareRecorderSendTransition()" in transition
    assert "recorderCameraClosing ||" in java_block(BASE, "protected final void updateZentibaZoom(")
    assert "if (state != 3) prepareRecorderSendTransition();" in java_block((C / "InstantCameraView.java").read_text(), "public void send(int state,")
    assert "prepareRecorderSendTransition();" in java_block((C / "InstantCameraView2.java").read_text(), "public void send(")
    chat = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
    assert "prepareRecorderSendTransition();" in java_block(chat, "private void runCloseInstantCameraAnimation()")
    assert "cameraContainer.setImageReceiver(imageReceiver);\n                                    instantCameraView.prepareRecorderSendTransition();" in chat
