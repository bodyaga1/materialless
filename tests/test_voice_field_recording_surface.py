"""Exercise the voice field's real row fitting and the recording-entry rendering gates."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui'


def test_recording_overlay_geometry(tmp_path):
    source = (ROOT / 'VoiceLive/VoiceFieldOverlay.java').read_text()
    block = java_block(source, 'private static void fitLanguageRow(')
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    probe = tmp_path / 'VoiceRowProbe.java'
    probe.write_text('''class VoiceRowProbe {\n''' + block + '''
        static void check(boolean b) { if (!b) throw new AssertionError(); }
        public static void main(String[] args) {
            float[] out=new float[4];
            // Normal and narrow portrait, long localized labels, and narrow split/landscape fit.
            for (float width : new float[]{90, 130, 180, 240, 460}) {
                for (float label : new float[]{56, 160, 300}) {
                    fitLanguageRow(width,label,90,36,8,44,true,true,out);
                    check(out[0]>=0 && out[0]<=width);
                    check(out[1]==36 || out[1]==90);
                    if (out[3]==0) check(out[0]+8+out[1]<=width+.01f);
                    if (out[3]!=0) check(out[1]==36);
                    fitLanguageRow(width,label,90,36,8,44,false,true,out);
                    check(out[0]==Math.min(width,label)&&out[1]==0&&out[3]==0);
                }
            }
            fitLanguageRow(56,300,90,36,8,44,true,true,out);
            check(out[3]>0 && out[1]==36 && out[0]==56);
            fitLanguageRow(100,300,90,36,8,44,true,false,out);
            check(out[3]==0 && out[0]+8+out[1]==100);
        }
    }''')
    subprocess.run([javac,'-d',str(tmp_path),str(probe)],check=True,timeout=30)
    subprocess.run([java,'-cp',str(tmp_path),'VoiceRowProbe'],check=True,timeout=30)


def test_recording_entry_keeps_live_field_controls_and_classic_glow():
    voice = (ROOT / 'VoiceLive/VoiceFieldOverlay.java').read_text()
    controller = (ROOT / 'VoiceLive/VoiceLiveController.java').read_text()
    assert 'new VoiceFieldOverlay(context, host.getResourcesProvider()' in controller
    assert 'host.getFieldFrame(out, paused)' in controller
    assert 'curB = styled() ? frame.bottom' in voice
    assert 'field.right = Math.min(field.right, frame.right)' in voice
    assert 'statusBounds.inset(half, half)' in voice
    assert 'drawStatusRim(canvas, field, rad' in voice and 'glow.draw(canvas, field, rad' in voice
    assert 'tintGlowR = dark && !styled()' in voice
    assert 'if (!busy || styled()) return;' in voice
    assert 'TextUtils.ellipsize(name, labelPaint' in voice
    assert 'sendTextRect.set(sl, sb - h, styled() ? Math.min(field.right' in voice
    for action in ('delegate.onSendText()', 'delegate.onEnhance()', 'delegate.onStylesMenu()', 'delegate.onLanguageClick()', 'delegate.onSpeechSettingsClick()', 'delegate.onFieldTap()'):
        assert action in java_block(voice,'public boolean onTouchEvent(')
    dictation = (ROOT/'Dictation/DictationController.java').read_text()
    draw = java_block(dictation,'private void drawGlow(')
    assert 'plateFocusBounds.inset(half, half)' in draw
    assert 'setReflection(0f, 0f)' in draw and 'glow.draw(canvas, bubble' in draw
    overlay = (ROOT/'Dictation/DictationOverlay.java').read_text()
    glass = java_block(overlay,'private void drawGlass(')
    assert 'Theme.key_chat_messagePanelBackground' in glass and 'glass.draw(canvas)' in glass
    assert 'if (!styled()) GlassLight.drawReflection' in overlay
