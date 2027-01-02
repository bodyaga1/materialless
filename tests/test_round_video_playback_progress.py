"""Expressive round-video ring for playback and both recording implementations."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
CELL = (ROOT / 'org/telegram/ui/Cells/ChatMessageCell.java').read_text()
RING = (ROOT / 'app/exteraless/player/RoundVideoPlaybackProgress.java').read_text()
RECORD = (ROOT / 'org/telegram/ui/Components/RoundVideoProgressView.java').read_text()


def test_round_video_playback_entrypoint_keeps_native_seek_and_recording():
    route = java_block(CELL, 'public void drawRoundProgress(')
    assert 'currentMessageObject.type == MessageObject.TYPE_ROUND_VIDEO' in route
    assert 'BuiltInFeatures.expressiveSettings()' in route
    assert 'expressiveRoundPlayback.draw(canvas, rect, audioProgress, roundSeekbarOutProgress, roundSeekbarOutAlpha' in route
    assert 'roundProgressAlpha * (!hasLinkPreview ? 1f - getVideoTranscriptionProgress() : 1f)' in route
    assert 'expressiveRoundPlayback.drawThumb(canvas, seekbarRoundX, seekbarRoundY' in route
    assert route.count('Math.sin(Math.toRadians(-360 * audioProgress + 180)) * radius') == 2
    assert route.count('Math.cos(Math.toRadians(-360 * audioProgress + 180)) * radius') == 2
    assert 'canvas.drawArc(rect, -90, 360 * audioProgress, false, Theme.chat_radialProgressPaint)' in route
    seek = java_block(CELL, 'private boolean checkRoundSeekbar(')
    assert 'Math.atan2(localY, localX)) + 90' in seek
    assert 'MediaController.getInstance().seekToProgress(currentMessageObject, p)' in seek
    assert 'MediaController.getInstance().playMessage(currentMessageObject)' in seek
    assert 'expressiveRoundPlayback' not in seek
    assert 'resetMotion' not in RING
    assert 'RoundVideoPlaybackProgress' in RECORD
    assert 'canvas.drawArc(arcBounds, -90f, progress * 360f, false, progressPaint)' in RECORD


def test_recording_uses_shared_ring_without_changing_lifecycle():
    legacy = (ROOT / 'org/telegram/ui/Components/InstantCameraView.java').read_text()
    modern = (ROOT / 'org/telegram/ui/Components/InstantCameraView2.java').read_text()
    draw = java_block(legacy, '\n    protected void onDraw(Canvas canvas)')
    assert 'longRoundSession.ringFraction(recordedTime)' in draw
    assert 'expressiveRecordingRing.drawRecording(canvas, rect, progress, paint.getAlpha() / 255f' in draw
    assert 'canvas.drawArc(rect, -90, 360 * progress, false, paint)' in draw
    assert 'BuiltInFeatures.expressiveSettings()' in draw
    assert 'new RoundVideoProgressView(context, resourcesProvider)' in modern
    assert 'progressView.setProgress(longRoundSession.ringFraction(duration))' in modern
    draw = java_block(RECORD, 'protected void dispatchDraw(Canvas canvas)')
    assert 'expressiveRing.drawRecording(canvas, arcBounds, progress, progressPaint.getAlpha() / 255f' in draw
    assert 'BuiltInFeatures.expressiveSettings()' in draw
    assert 'canvas.drawOval(arcBounds, backgroundPaint)' in draw
    assert 'expressiveRing.drawShapedRecording' in draw
    assert 'BuiltInFeatures.expressiveSettings() || recorderPanel' in draw
    assert 'if (iosStyle)' in draw
    assert 'canvas.drawArc(arcBounds, -90f, progress * 360f, false, iosProgressPaint)' in draw


def test_playback_ring_geometry_and_no_extra_clock(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    assert 'indicator.drawArc(canvas, arc, from, to - from, paint)' in RING
    assert 'M3WaveGeometry' not in RING and 'postInvalidateOnAnimation' not in RING
    source = RING[RING.index('public final class RoundVideoPlaybackProgress {'):]
    source = source.replace('public final class RoundVideoPlaybackProgress', 'class RoundVideoPlaybackProgress')
    fakes = """
import java.util.ArrayList;
class Color {static int WHITE=0xffffffff,BLACK=0xff000000;}
class ColorUtils{
    static int blendARGB(int a,int b,float f){
        int result=0xff000000;
        for(int shift:new int[]{0,8,16})result|=Math.round(((a>>shift)&255)*(1-f)+((b>>shift)&255)*f)<<shift;
        return result;
    }
}
class Context {}
class RectF {
    float left,top,right,bottom;
    void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}
    float width(){return right-left;}float height(){return bottom-top;}
    float centerX(){return (left+right)/2;}float centerY(){return(top+bottom)/2;}
}
class Paint {
    static int ANTI_ALIAS_FLAG=1;
    enum Style{FILL,STROKE} enum Cap{ROUND} enum Join{ROUND}
    Style style; float stroke; int color,alpha;
    Paint(int f){}void setStyle(Style style){this.style=style;}
    void setStrokeWidth(float width){stroke=width;}void setStrokeCap(Cap cap){}void setStrokeJoin(Join join){}
    void setColor(int color){this.color=color;}void setAlpha(int alpha){this.alpha=alpha;}
}
class Canvas {
    record Mark(String type,float from,float to,float stroke,int color,int alpha,float radius,float x,float y,
                float amplitude,float wavelength,float phase){}
    ArrayList<Mark> marks=new ArrayList<>();
    void reset(){marks.clear();}
    void drawCircle(float x,float y,float radius,Paint p){
        marks.add(new Mark("circle",0,360,p.stroke,p.color,p.alpha,radius,x,y,0,0,0));
    }
    void drawArc(RectF arc,float start,float sweep,boolean center,Paint p){
        if(sweep<0||start<-90||start+sweep>270.001f)throw new AssertionError(start+" "+sweep);
        marks.add(new Mark("arc",start,start+sweep,p.stroke,p.color,p.alpha,arc.width()/2,arc.centerX(),arc.centerY(),0,0,0));
    }
}
// Verify actual caller geometry without faking native cap rendering.
class MateriallessCircularIndicator {
    MateriallessCircularIndicator(Context context){if(context==null)throw new AssertionError();}
    void drawArc(Canvas c,RectF arc,float start,float sweep,Paint p){
        if(sweep<=0||start<-90||start+sweep>270.001f)throw new AssertionError("MDC argument");
        c.marks.add(new Canvas.Mark("native",start,start+sweep,p.stroke,p.color,p.alpha,
                arc.width()/2,arc.centerX(),arc.centerY(),0,0,0));
    }
}
"""
    source = source.replace('dpf2(', 'RoundProbe.dpf2(')
    probe = """
public class RoundProbe {
    static float density=1f;
    static float dpf2(float f){return f*density;}
    static void check(boolean b){if(!b)throw new AssertionError();}
    static Canvas.Mark last(Canvas c){return c.marks.get(c.marks.size()-1);}
    static void close(float a,float b){check(Math.abs(a-b)<.001f);}
    public static void main(String[] args) {
        final int accent=0xff739bdf,active=RoundVideoPlaybackProgress.activeColor(accent);
        for(float d:new float[]{1f,1.25f,2.625f,3.5f}){
            density=d;
            RoundVideoPlaybackProgress ring=new RoundVideoPlaybackProgress(new Context());Canvas c=new Canvas();
            RectF bounds=new RectF();bounds.set(6*d,6*d,194*d,194*d);
            float lastEnd=-90;
            for (float progress : new float[]{0f,.01f,.25f,.75f,1f}) {
                c.reset();ring.drawShapedRecording(c,bounds,progress,1f,accent,false);
                check(c.marks.size()==(progress>0?2:1));
                check(c.marks.get(0).from()==52f&&c.marks.get(0).to()==128f);
                close(c.marks.get(0).stroke(),3*d);
                if(progress>0){
                    close(last(c).to(),128f);
                    close(last(c).to()-last(c).from(),76f*progress);
                }
                c.reset();ring.drawRecording(c,bounds,progress,1f,accent);
                check(last(c).type().equals("native"));
                close(last(c).stroke(),4*d);
                close(last(c).radius(),94*d);
                if(progress>0){
                    check(last(c).color()==active);
                    check(last(c).to()>lastEnd);
                    lastEnd=last(c).to();
                }
                if(progress==1f) {close(last(c).from(),-90f);close(last(c).to(),270f);}
            }
            c.reset();ring.draw(c,bounds,.25f,0f,0f,1f,accent);
            check(c.marks.size()==3);
            Canvas.Mark track=c.marks.get(0),rim=c.marks.get(1),fill=last(c);
            check(track.type().equals("native")&&fill.type().equals("native"));
            check(fill.color()==active&&track.color()!=active&&rim.color()==Color.BLACK);
            close(fill.stroke(),4*d);
            float halfGap=(float)Math.toDegrees(4*d/(94*d))/2f;
            close(fill.from(),-90f+halfGap);close(fill.to(),-halfGap);
            close(track.from(),halfGap);close(track.to(),270f-halfGap);
            close(track.radius(),fill.radius());close(rim.from(),fill.from());close(rim.to(),fill.to());
            for(float progress:new float[]{0f,.00001f,.0002f,.01f,.5f,.99f,.99999f,1f,Float.NaN}){
                c.reset();ring.draw(c,bounds,progress,0f,0f,.5f,accent);
                for(Canvas.Mark mark:c.marks)check(mark.alpha()<=128&&mark.stroke()<=4.7f*d+.001f);
            }
            c.reset();ring.draw(c,bounds,.02f,.98f,.7f,1f,accent);
            check(c.marks.size()>=4); // both rings during original seek-wrap crossfade
            c.reset();ring.drawThumb(c,194*d,100*d,8*d,.7f,accent);
            check(c.marks.size()==2&&last(c).radius()==8*d&&last(c).color()==active);
            c.reset();ring.drawShapedRecording(c,bounds,.5f,1f,accent,true);
            check(c.marks.size()==2&&last(c).type().equals("native"));
            close(last(c).to(),128f);close(last(c).from(),90f+halfGap);
            close(c.marks.get(0).to(),90f-halfGap);close(c.marks.get(0).from(),52f);
            close(last(c).stroke(),4*d);
            c.reset();ring.drawRecording(c,bounds,.5f,0f,accent);check(c.marks.isEmpty());
        }
    }
}
"""
    path = tmp_path / 'RoundProbe.java'
    path.write_text(fakes + source + probe)
    subprocess.run(['javac', str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'RoundProbe'], check=True)
