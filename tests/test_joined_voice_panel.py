"""Regression coverage for the shared pin + voice/round mini-player surface."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
GEOMETRY = ROOT / "app/exteraless/appearance/JoinedVoicePanelGeometry.java"


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_joined_surface_grows_and_reverses_without_shifting_first_edge(tmp_path):
    probe = tmp_path / "JoinedVoiceProbe.java"
    probe.write_text("""
import app.exteraless.appearance.JoinedVoicePanelGeometry;
class JoinedVoiceProbe {
    static void same(float actual, float expected) {
        if (Math.abs(actual-expected)>0.01f) throw new AssertionError(actual + " != " + expected);
    }
    public static void main(String[] args) {
        for (int density = 1; density <= 6; density++) {
            float pinTop=7*density, pinBottom=55*density;
            float voiceTop=59*density, voiceBottom=107*density;
            // Pinned-only -> voice row -> pinned-only: exact endpoints and
            // monotonic reversible extension including the old 4dp gap.
            same(JoinedVoicePanelGeometry.top(pinTop, voiceTop), pinTop);
            same(JoinedVoicePanelGeometry.bottom(pinBottom, voiceBottom,0),pinBottom);
            same(JoinedVoicePanelGeometry.bottom(pinBottom, voiceBottom,1),voiceBottom);
            float previous=pinBottom;
            for (int index=0; index<=100; index++) {
                float t=index/100f;
                float bottom=JoinedVoicePanelGeometry.bottom(pinBottom,voiceBottom,t);
                if (bottom < previous) throw new AssertionError("non-monotonic expansion");
                same(bottom,pinBottom+(voiceBottom-pinBottom)*t);
                previous=bottom;
                // Pin appearing/disappearing while voice stays visible.
                // Its row moves into the old top position without moving the top plate.
                same(JoinedVoicePanelGeometry.top(pinTop,pinTop+52*density*t),pinTop);
            }
            same(JoinedVoicePanelGeometry.bottom(pinBottom,voiceBottom,-1),pinBottom);
            same(JoinedVoicePanelGeometry.bottom(pinBottom,voiceBottom,2),voiceBottom);
        }
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(GEOMETRY), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "JoinedVoiceProbe"], check=True)


def test_real_chat_pin_and_playback_paths_use_one_surface_and_original_handlers():
    chat = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
    stack = (ROOT / "org/telegram/ui/Components/ChatActivityTopPanelLayout.java").read_text()
    voice = (ROOT / "org/telegram/ui/Components/FragmentContextView.java").read_text()
    draw = java_block(stack, "protected void dispatchDraw(")
    assert "drawJoinedVoicePlate(canvas);" in draw
    assert "super.dispatchDraw(canvas);" in draw
    assert "drawingJoinedVoice = false;" in draw
    surface = java_block(stack, "private void drawJoinedVoicePlate(")
    assert "JoinedVoicePanelGeometry.bottom(pinBottom, voiceBottom, voiceAlpha)" in surface
    assert "getMetadata().getTotalHeight()" in surface
    assert "Math.max(pinAlpha, voiceAlpha)" in surface
    assert "pinEntry == null || voiceEntry == null" in surface
    assert "top > pinTop + dp(1) && top < voiceTop - dp(1)" in surface
    assert "canvas.clipPath(joinedVoiceClip)" in java_block(stack, "protected boolean drawChild(")
    assert "setPinnedMessagePanel(pinnedMessageView)" in java_block(chat, "private void createPinnedMessageView(")
    assert "topPanelLayout.isDrawingJoinedPin(panel)" in java_block(chat, "private void drawPinnedTextPlate(")
    assert "isDrawingJoinedVoice(this)" in java_block(voice, "protected void dispatchDraw(@NonNull Canvas canvas)")
    assert "if (!joined)" in java_block(voice, "protected void dispatchDraw(@NonNull Canvas canvas)")
    assert "canvas.drawArc(voicePlateRect" in java_block(voice, "protected void dispatchDraw(@NonNull Canvas canvas)")
    player = java_block(voice, "private void checkPlayer(")
    assert "messageObject.isVoice() || messageObject.isRoundVideo()" in player
    assert "applySpeechControls(messageObject);" in player
    assert "chatSpeech && hasChatVoicePill()" in java_block(voice, "public boolean hasChatSpeechBar()")
    controls = java_block(voice, "private void applySpeechControls(")
    assert "speechAvatar.getImageReceiver().setCurrentAccount(message.currentAccount)" in controls
    assert "message.messageOwner.fwd_from.from_name != null" in controls
    assert "playButton.setLayoutParams(" in controls and "setOnClickListener(" not in controls
    reset = java_block(voice, "private void resetSpeechControls(")
    assert "speechAvatar.setVisibility(GONE)" in reset and "speechAvatar.setImageDrawable(null)" in reset
    assert "playButton.setLayoutParams(LayoutHelper.createFrame(36, 36, Gravity.TOP | Gravity.LEFT" in reset
    assert "MaterialMotion.enabled()" in java_block(stack, "public void setViewVisible(")
    assert " ? 1.5f : 5f" in java_block(stack, "protected void onMeasure(")
