from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
COMPOSER = ROOT / "org/telegram/ui/Components/ChatActivityEnterView.java"
PLATE = ROOT / "app/exteraless/appearance/InputPlate.java"


def test_original_recording_controls_preserved_and_only_targeted_fixes_remain():
    src = COMPOSER.read_text()
    assert "recordFooterDelete" not in src and "recordFooterPause" not in src
    assert "recordPreviewResume" not in src and "recordFooterSamples" not in src
    assert "drawComposerRecordingButton" not in src
    panel = java_block(src, "private void createRecordPanel()")
    assert "new SlideTextView" in panel and "recordTimerView = new TimerView" in panel
    assert "new RecordDot" in panel
    for native_action in ("delegate.toggleVideoRecordingPause()", "MediaController.getInstance().toggleRecordingPause(voiceOnce)", "trimCurrentRecording("):
        assert native_action in src
    assert "getMeasuredWidth() / 2f - dp(2) * (1f - binK)" in src
    assert "canvas.scale(ds, ds, cxDot, cyDot)" in src
    preview = java_block(src, "private void createRecordAudioPanel()")
    assert "canvas.scale(24f / 28f, 24f / 28f, getWidth() / 2f, getHeight() / 2f)" in preview
    assert "!bin.isRunning()" in preview and "!audioTimelineView.isVacuuming()" in preview
    assert "startNewVoiceDeleteVacuum()" in preview and "resetRecordedState()" in preview
    plate = PLATE.read_text()
    place = java_block(plate, "private static void placePreview(")
    assert 'video ? "videoTimelineView" : "audioTimelineView"' in place
    assert "previewTrackMargins(" in place and "restorePreviewTrack(st)" in place
    assert "st.trashCircle.setColor(st.dark)" in place
    assert "!view.isRecordDeleteTransitionRunning()" in place
    assert "getMaterialPreviewResumeSpace" not in plate


def test_paused_track_bounds_fit_real_pill_and_parent(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    source = PLATE.read_text()
    methods = java_block(source, "private static boolean previewTrackMargins(") + java_block(source, "private static float rightX(")
    probe = tmp_path / "RecordingTrackGeometry.java"
    probe.write_text("""
class RecordingTrackGeometry {
    static final float DIAM = 140f;
    static float density=1;
    static class AndroidUtilities { static int dp(float x){return Math.round(x*density);} }
    static class Rect { int left,top,right,bottom; void set(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;} }
""" + methods + """
    public static void main(String[] args) {
        for(float d:new float[]{1,1.5f,2,2.625f,3.5f}) {
            density=d;
            for(int dpWidth:new int[]{220,245,320,393,700,850}) {
                int w=AndroidUtilities.dp(dpWidth);
                float s=Math.min(w/1080f,AndroidUtilities.dp(46)/DIAM);
                int pw=w-AndroidUtilities.dp(44), ph=AndroidUtilities.dp(44);
                Rect o=new Rect();
                for(float cy:new float[]{ph/2f,ph/2f-4,ph/2f+4}) {
                    if(!previewTrackMargins(w,pw,ph,0,pw,ph,s,cy,o)) throw new AssertionError("no fit");
                    if(o.left<0||o.right<0||o.bottom<0||o.left+o.right>=pw||o.top<=0||o.top+o.bottom>ph)
                        throw new AssertionError("out of parent");
                    if(o.left<210*s-1 || pw-o.right>rightX(w,s,870)+1)
                        throw new AssertionError("outside pill");
                }
            }
        }
        Rect o=new Rect();
        if(previewTrackMargins(10,1,1,0,1,1,1,0,o)) throw new AssertionError("impossible width");
    }
}
""")
    subprocess.run([javac,"-d",str(tmp_path),str(probe)],check=True,timeout=30)
    subprocess.run([java,"-cp",str(tmp_path),"RecordingTrackGeometry"],check=True,timeout=30)
