"""Exercise the voice field's real row fitting and the recording-entry rendering gates."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'


def test_recording_entry_keeps_live_field_controls_and_classic_glow():
    voice = (ROOT / 'VoiceLive/VoiceFieldOverlay.java').read_text()
    controller = (ROOT / 'VoiceLive/VoiceLiveController.java').read_text()
    assert 'new VoiceFieldOverlay(context, host.getResourcesProvider()' in controller
    assert 'host.getFieldFrame(out, paused)' in controller
    assert "private static void fitLanguageRow(" not in voice
    assert "glow.draw(canvas, field, rad" in voice
    for action in ('delegate.onSendText()', 'delegate.onEnhance()', 'delegate.onStylesMenu()', 'delegate.onLanguageClick()', 'delegate.onSpeechSettingsClick()', 'delegate.onFieldTap()'):
        assert action in java_block(voice,'public boolean onTouchEvent(')
    dictation = (ROOT/'Dictation/DictationController.java').read_text()
    assert 'glow.draw(canvas, bubble' in java_block(dictation,'private void drawGlow(')
    overlay = (ROOT/'Dictation/DictationOverlay.java').read_text()
    assert 'GlassLight.drawReflection' in overlay and 'glass.draw(canvas)' in java_block(overlay,'private void drawGlass(')
