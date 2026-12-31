"""The voice sheet shares native playback, profile and transport actions; M3 wave stays on elapsed time."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
AUDIO = (ROOT / "org/telegram/ui/Components/AudioPlayerAlert.java").read_text()
WAVE = (ROOT / "app/exteraless/player/WavySeekBar.java").read_text()


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_real_draw_path_uses_m3_metrics_flat_remaining_and_settles(tmp_path):
    methods = "\n".join(java_block(WAVE, signature) for signature in (
        "public void useMaterialWave()", "public void setPlaying(boolean value)",
        "private float left()", "private float right()",
        "protected void onDraw(@NonNull Canvas canvas)",
    )).replace("@NonNull ", "")
    probe = tmp_path / "VoiceWaveCheck.java"
    probe.write_text("""
public class VoiceWaveCheck {
    static final float TAU = (float)(Math.PI * 2);
    float wavelengthDp=34f, phaseSpeed=6f, maxAmplitude=dp(4);
    float amplitude, phase, progress, dragProgress;
    boolean playing, dragging, frozen;
    long lastFrame;
    int frames, width=260, height=32;
    static int dp(float v){return Math.round(v);}
    static float dpf2(float v){return v;}
    static class SystemClock {static long now=1000;static long elapsedRealtime(){return now;}}
    static class app {static class exteraless {static class appearance {static class MaterialMotion {
        static boolean on=true;static boolean enabled(){return on;}
    }}}}
    static class Paint {}
    static class Path {
        float first,last,minY,maxY;
        void rewind(){minY=Float.MAX_VALUE;maxY=-Float.MAX_VALUE;}
        void moveTo(float x,float y){first=x;lineTo(x,y);}
        void lineTo(float x,float y){last=x;minY=Math.min(minY,y);maxY=Math.max(maxY,y);}
    }
    static class RectF {
        float l,t,r,b;
        void set(float l,float t,float r,float b){this.l=l;this.t=t;this.r=r;this.b=b;}
    }
    static class Canvas {
        int waves,lines,handles;float waveEnd,span,restStart,restEnd,thumbLeft,thumbRight;
        void drawPath(Path p,Paint paint){waves++;waveEnd=p.last;span=p.maxY-p.minY;if(p.first>p.last)throw new AssertionError();}
        void drawLine(float a,float b,float c,float d,Paint p){lines++;restStart=a;restEnd=c;if(b!=d||a>c)throw new AssertionError("remaining track is not flat");}
        void drawCircle(float x,float y,float r,Paint p){}
        void drawRoundRect(RectF r,float a,float b,Paint p){handles++;thumbLeft=r.l;thumbRight=r.r;}
    }
    Paint wavePaint=new Paint(),trackPaint=new Paint(),fillPaint=new Paint();
    Path path=new Path();
    RectF rect=new RectF();
    int getWidth(){return width;} int getHeight(){return height;}
    void invalidate(){} void postInvalidateOnAnimation(){frames++;}
""" + methods + """
    static void expect(boolean v,String m){if(!v)throw new AssertionError(m);}
    Canvas draw(){SystemClock.now+=16;Canvas c=new Canvas();onDraw(c);return c;}
    public static void main(String[] args) {
        VoiceWaveCheck p=new VoiceWaveCheck();
        expect(p.wavelengthDp==34f&&p.phaseSpeed==6f,"music defaults preserved");
        p.useMaterialWave();
        expect(p.wavelengthDp==40f && p.maxAmplitude==3f && Math.abs(p.phaseSpeed-TAU*15/40)<.0001,"M3 motion metrics");
        p.progress=.125f;p.setPlaying(true);
        Canvas c=null;
        for(int i=0;i<180;i++)c=p.draw();
        expect(c.waves==1&&c.lines==1&&c.handles==1,"played wave plus unplayed straight track");
        expect(c.waveEnd<c.thumbLeft&&c.restStart>c.thumbRight,"gaps and only elapsed wave");
        expect(c.span>0&&c.span<=6.01,"actual moving amplitude");
        p.setPlaying(false);
        for(int i=0;i<240;i++)c=p.draw();
        expect(p.amplitude==0&&c.span==0,"pause settles wave");
        int frames=p.frames;p.draw();expect(p.frames==frames,"paused view stops frame requests");
        p.setPlaying(true);app.exteraless.appearance.MaterialMotion.on=false;c=p.draw();
        expect(c.span==0,"reduced motion is static");
        p.progress=0;c=p.draw();expect(c.waves==0&&c.lines==1,"zero progress has no elapsed section");
        p.progress=1;c=p.draw();expect(c.waves==1&&c.lines==0,"full progress has no remaining section");
        p.frozen=true;frames=p.frames;p.draw();expect(p.frames==frames,"dismissed/hidden wave not scheduled");
    }
}
""")
    subprocess.run(["javac", "-d", str(tmp_path), str(probe)], check=True, timeout=30)
    subprocess.run(["java", "-cp", str(tmp_path), "VoiceWaveCheck"], check=True, timeout=30)


def test_voice_sheet_keeps_native_controls_and_account_guards():
    constructor = java_block(AUDIO, "public AudioPlayerAlert(final Context context, Theme.ResourcesProvider resourcesProvider)")
    layout = java_block(AUDIO, "private void configureVoiceLayout(")
    assert "BuiltInFeatures.expressiveSettings() && messageObject != null" in constructor
    assert "messageObject.isVoice() && MediaController.getInstance().currentSavedMusicList == null" in constructor
    assert "if (expressiveVoicePlayer) configureVoiceLayout(context, bottomView)" in constructor
    for control in ("playButton", "backwardButton", "forwardButton", "playbackSpeedButton", "optionsButton",
                    "titleTextView", "authorTextView", "progressView", "timeTextView", "durationTextView"):
        assert control in layout
    assert "voiceSeekBar.useMaterialWave()" in layout
    assert "playing.currentAccount == currentAccount && playing == lastMessageObject" in layout
    assert "(target == null || target == playing)" in layout
    assert "MediaController.getInstance().seekToProgress(playing, progress)" in layout
    assert "setFrozen(true)" in java_block(AUDIO, "public void dismiss()")
    download = java_block(AUDIO, "private void checkIfMusicDownloaded(")
    assert "voiceSeekBar.setEnabled(false)" in download
    assert "voiceSeekBar.setEnabled(true)" in download
    assert "expressiveVoicePlayer || duration > 60 * 10" in java_block(AUDIO, "private void updateTitle(boolean shutdown)")
    assert "saveToProfile(messageObject1, true" in constructor
    assert "if (isMyList() || noforwards)" in java_block(AUDIO, "private void setVisibleInProfile(")
    assert "fwd_from.from_name != null" in java_block(AUDIO, "private void bindVoiceAvatar(")
    # A single voice sheet reserves exactly enough space for its three sections and footer.
    assert "playerHeightDp()" in constructor and "playerHeightDp()" in java_block(AUDIO, "private void updateTitle(boolean shutdown)")
