from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
COMPOSER = ROOT / 'org/telegram/ui/Components/ChatActivityEnterView.java'


def test_recording_footer_native_actions_and_pack():
    src = COMPOSER.read_text()
    footer = java_block(src, 'private float recordingFooterProgress()')
    for marker in ('!recordingAudioVideo', '!sendButtonVisible', 'recordPanel.getVisibility() != VISIBLE',
                   'InputPlate.styled(this)', 'dictHold()', 'VoiceLive.isFieldMode()', 'slideText.cancelToProgress'):
        assert marker in footer
    panel = java_block(src, 'private void createRecordPanel()')
    assert 'slideText.onCancelButtonPressed()' in panel
    assert 'controlsView.performRecordingPause()' in panel
    assert 'getString(R.string.AccActionPause)' in panel
    pause = java_block(src, 'private void performRecordingPause()')
    for marker in ('delegate.toggleVideoRecordingPause()', 'MediaController.getInstance().toggleRecordingPause(voiceOnce)',
                   'trimCurrentRecording(', 'dictTogglePause()'):
        assert marker in pause
    assert 'recordFooterSample(animateToAmplitude)' in java_block(src, 'public void setAmplitude(double value)')
    trash = java_block(src, 'private boolean drawPackedRecordingTrash(')
    for marker in ('getCacheGeneration()', 'BaseIconPacks.getSelected()', 'getDrawable(R.drawable.msg_delete)',
                   'IconObserver.log(R.drawable.msg_delete)', 'recordingTrashIcon.setTint(color)'):
        assert marker in trash
    preview = java_block(src, 'private void createRecordAudioPanel()')
    assert 'audioTimelineView.isVacuuming()' in preview
    assert 'getString(R.string.AccActionResume)' in preview
    assert 'controlsView.performRecordingPause()' in preview
    plate = (ROOT / 'app/exteraless/appearance/InputPlate.java').read_text()
    assert '+ view.getMaterialPreviewResumeSpace()' in plate
    assert '!view.isRecordDeleteTransitionRunning()' in plate
    assert 'if (footer >= .85f) pauseRect.setEmpty()' in src


def test_actual_footer_geometry_and_waveform_spacing(tmp_path):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    source = COMPOSER.read_text()
    methods = java_block(source, 'private float recordFooterDiameter()') + java_block(source, 'private void updateRecordingFooterBounds()')
    probe = tmp_path / 'RecordGeometry.java'
    probe.write_text('''
    class RecordGeometry {
        static class Panel { int w, h; int getWidth(){return w;} int getHeight(){return h;} }
        static class RectF { float left, right, top, bottom; void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;} }
        Panel recordPanel = new Panel(); RectF recordFooterCapsule = new RectF();
        static final int DEFAULT_HEIGHT=44;
        float density;
        int dp(float x){return Math.round(x*density);}
    ''' + methods + '''
        public static void main(String[] args) {
            for(float density:new float[]{1,1.5f,2,2.625f,3.5f}) {
                for(int w:new int[]{220,245,320,400,700}) {
                    RecordGeometry g=new RecordGeometry();g.density=density;
                    g.recordPanel.w=g.dp(w);g.recordPanel.h=g.dp(44);
                    g.updateRecordingFooterBounds();
                    float d=g.recordFooterDiameter(), left=g.dp(8), right=g.recordPanel.w-g.dp(6);
                    if (g.recordFooterCapsule.left < left+d || g.recordFooterCapsule.right > right-d
                       || g.recordFooterCapsule.right <= g.recordFooterCapsule.left
                       || g.recordFooterCapsule.top<0 || g.recordFooterCapsule.bottom>g.recordPanel.h) throw new AssertionError();
                }
            }
        }
    }''')
    subprocess.run([javac,'-d',str(tmp_path),str(probe)],check=True,timeout=30)
    subprocess.run([java,'-cp',str(tmp_path),'RecordGeometry'],check=True,timeout=30)
