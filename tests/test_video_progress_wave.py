"""Video seek rendering uses real playback, preserves chapters and collapses to a thin indicator."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui"
def test_video_wave_geometry_and_player_wiring(tmp_path):
    source = (ROOT / "Components/VideoPlayerSeekBar.java").read_text()
    viewer = (ROOT / "PhotoViewer.java").read_text()
    assert "wavy && (timestamps == null || timestamps.isEmpty())" in source
    assert "setWavyPlaying(playWhenReady && playbackState == ExoPlayer.STATE_READY)" in viewer
    assert "setWavyPlaying(false)" in java_block(viewer, "private void releasePlayer(boolean onClose)")
    assert "playerLooping || useCompactVideoProgress()" in viewer
    assert "getNewSliderStyle()" in java_block(viewer, "private void onPhotoShow(")
    assert "transitionProgress > 0f || width <= thumbWidth" in source
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    probe = tmp_path / "WaveProbe.java"
    block = java_block(source, "private void drawWavy(Canvas canvas, float thumbPosition)")
    # The source body runs unmodified against simple draw recorders instead of Android.
    probe.write_text('''public class WaveProbe {
      int width=300,height=48,thumbWidth=24,horizontalPadding=2,lineHeight=4,smallLineHeight=2;
      float transitionProgress, wavePhase, bufferedProgress=.8f;
      long waveFrameTime;
      int progressColor=0xffffffff,smallLineColor=0x59ffffff,backgroundColor=0x33ffffff,cacheColor=0x55ffffff,backgroundSelectedColor=0x44ffffff;
      boolean pressed,selected,wavyPlaying=true;
      static class AndroidUtilities {
        static float lerp(float a,float b,float t){return a+(b-a)*t;}
        static float dpf2(float x){return x;}
      }
      static class Color {static int alpha(int c){return c>>>24;}}
      static class ColorUtils {
        static int setAlphaComponent(int c,int a){return (c&0xffffff)|(a<<24);}
        static int blendARGB(int a,int b,float t){return a;}
      }
      static class app {static class exteraless {static class appearance {static class MaterialMotion {
        static boolean on=true; static boolean enabled(){return on;}
      }}}}
      static class SystemClock {static long time=1000;static long elapsedRealtime(){return time;}}
      static class View {int getWidth(){return 400;}}
      View parentView=new View();
      static class Rect {float l,t,r,b;float centerY(){return 24;}void set(float l,float t,float r,float b){this.l=l;this.t=t;this.r=r;this.b=b;}}
      Rect rect=new Rect();
      static class Paint {
        enum Style {FILL,STROKE} enum Cap {ROUND} enum Join {ROUND}
        float width;void setStyle(Style s){}void setStrokeWidth(float w){width=w;}
        void setStrokeCap(Cap c){}void setStrokeJoin(Join j){}void setColor(int c){}
      }
      Paint wavePaint=new Paint();
      static class Path {float first,last;int points;void rewind(){points=0;}
        void moveTo(float x,float y){first=last=x;points++;}
        void lineTo(float x,float y){last=x;points++;}
      }
      Path wavePath=new Path();
      static class Canvas {
        int lines,paths,handles;float lastX, lastWidth;
        void drawLine(float a,float b,float c,float d,Paint p){if(c<a)throw new AssertionError("reverse");lines++;lastX=c;lastWidth=p.width;}
        void drawPath(Path path,Paint p){if(path.points<2||path.last<path.first)throw new AssertionError();paths++;}
        void drawRoundRect(Rect r,float a,float b,Paint p){if(r.r<r.l||r.b<r.t)throw new AssertionError();handles++;}
      }
       ''' + block + '''
      static void check(boolean yes){if(!yes)throw new AssertionError();}
      public static void main(String[] args){
        WaveProbe p=new WaveProbe();
        Canvas c=new Canvas();p.drawWavy(c,138);check(c.paths==1&&c.handles==1&&c.lines==2);
        SystemClock.time+=17;c=new Canvas();p.drawWavy(c,140);check(p.wavePhase>0&&c.paths==1);
        p.wavyPlaying=false;c=new Canvas();p.drawWavy(c,140);check(c.paths==0&&c.handles==1&&p.waveFrameTime==0);
        p.wavyPlaying=true;app.exteraless.appearance.MaterialMotion.on=false;c=new Canvas();p.drawWavy(c,140);check(c.paths==0&&c.handles==1);
        app.exteraless.appearance.MaterialMotion.on=true;
        p.transitionProgress=1;c=new Canvas();p.drawWavy(c,138);check(c.paths==0&&c.handles==0&&c.lines==1&&c.lastWidth==2&&Math.abs(c.lastX-200)<.1f);
        c=new Canvas();p.drawWavy(c,0);check(c.lines==0&&c.handles==0);
        c=new Canvas();p.drawWavy(c,276);check(c.lines==1&&Math.abs(c.lastX-397)<.1f);
        p.transitionProgress=0;p.pressed=true;c=new Canvas();p.drawWavy(c,138);check(c.paths==0&&c.handles==1);
        p.width=20;c=new Canvas();p.drawWavy(c,0);check(c.lines==0&&c.paths==0&&c.handles==0);
      }
    }''')
    subprocess.run([javac, "-d", str(tmp_path), str(probe)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "WaveProbe"], check=True, timeout=30)
