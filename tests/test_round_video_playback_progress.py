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
    assert 'playing && !drawPause && mediaController.isPlayingMessageAndReadyToDraw' in route
    assert 'expressiveRoundPlayback.drawThumb(canvas, seekbarRoundX, seekbarRoundY' in route
    assert route.count('Math.sin(Math.toRadians(-360 * audioProgress + 180)) * radius') == 2
    assert route.count('Math.cos(Math.toRadians(-360 * audioProgress + 180)) * radius') == 2
    assert 'canvas.drawArc(rect, -90, 360 * audioProgress, false, Theme.chat_radialProgressPaint)' in route
    seek = java_block(CELL, 'private boolean checkRoundSeekbar(')
    assert 'Math.atan2(localY, localX)) + 90' in seek
    assert 'MediaController.getInstance().seekToProgress(currentMessageObject, p)' in seek
    assert 'MediaController.getInstance().playMessage(currentMessageObject)' in seek
    assert 'expressiveRoundPlayback' not in seek
    assert 'expressiveRoundPlayback.resetMotion()' in java_block(CELL, 'protected void onDetachedFromWindow()')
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
    assert 'progressView.setRecording(active)' in java_block(modern, 'private void setRecordingUiFrameClockActive(')
    assert 'progressView.setProgress(longRoundSession.ringFraction(duration))' in modern
    assert 'progressView.setRecording(false)' in java_block(modern, 'public void showCamera(')
    draw = java_block(RECORD, 'protected void dispatchDraw(Canvas canvas)')
    assert 'expressiveRing.drawRecording(canvas, arcBounds, progress, progressPaint.getAlpha() / 255f' in draw
    assert 'BuiltInFeatures.expressiveSettings()' in draw
    assert 'canvas.drawOval(arcBounds, backgroundPaint)' in draw
    assert 'expressiveRing.resetMotion()' in java_block(RECORD, 'protected void onDetachedFromWindow()')


def test_playback_ring_geometry_motion_and_visibility(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source = RING[RING.index('public final class RoundVideoPlaybackProgress {'):]
    source = source.replace('public final class RoundVideoPlaybackProgress', 'class RoundVideoPlaybackProgress')
    fakes = '''
import java.util.ArrayList;
class Color {static int WHITE=0xffffffff,BLACK=0xff000000;}
class ColorUtils{
    static int blendARGB(int a,int b,float f){
        int result=0xff000000;
        for(int shift:new int[]{0,8,16})result|=Math.round(((a>>shift)&255)*(1-f)+((b>>shift)&255)*f)<<shift;
        return result;
    }
}
class MaterialMotion{static boolean on=true;static boolean enabled(){return on;}}
class SystemClock{static long now=100;static long uptimeMillis(){return now;}}
class Rect {int left,top,right,bottom;}
class RectF {
    float left,top,right,bottom;
    void set(float l,float t,float r,float b){left=l;top=t;right=r;bottom=b;}
    float width(){return right-left;}float height(){return bottom-top;}
    float centerX(){return (left+right)/2;}float centerY(){return(top+bottom)/2;}
}
class View {
    static int VISIBLE=0;
    boolean attached=true,shown=true,clip=true;int redraws,windowVisibility=VISIBLE;
    boolean isAttachedToWindow(){return attached;}boolean isShown(){return shown;}
    int getWindowVisibility(){return windowVisibility;}
    boolean getLocalVisibleRect(Rect r){r.left=0;r.top=0;r.right=clip?500:0;r.bottom=clip?500:0;return true;}
    void postInvalidateOnAnimation(){redraws++;}
}
class Paint {
    static int ANTI_ALIAS_FLAG=1;
    enum Style{FILL,STROKE} enum Cap{ROUND} enum Join{ROUND}
    Style style; float stroke; int color,alpha;
    Paint(int f){}void setStyle(Style style){this.style=style;}
    void setStrokeWidth(float width){stroke=width;}void setStrokeCap(Cap cap){}void setStrokeJoin(Join join){}
    void setColor(int color){this.color=color;}void setAlpha(int alpha){this.alpha=alpha;}
}
class Path{
    ArrayList<float[]> points=new ArrayList<>();
    void rewind(){points.clear();}
    void moveTo(float x,float y){points.add(new float[]{x,y});}
    void lineTo(float x,float y){points.add(new float[]{x,y});}
}
class Canvas {
    record Mark(String type,float from,float to,float stroke,int color,int alpha,float radius,float x,float y){}
    ArrayList<Mark> marks=new ArrayList<>();
    float cx=100,cy=100,r=94;
    ArrayList<ArrayList<float[]>> waves=new ArrayList<>();
    void reset(){marks.clear();waves.clear();}
    void drawCircle(float x,float y,float radius,Paint p){marks.add(new Mark("circle",0,360,p.stroke,p.color,p.alpha,radius,x,y));}
    void drawArc(RectF arc,float start,float sweep,boolean center,Paint p){
        if(sweep<0||start<-90||start+sweep>270.001f)throw new AssertionError(start+" "+sweep);
        marks.add(new Mark("arc",start,start+sweep,p.stroke,p.color,p.alpha,arc.width()/2,arc.centerX(),arc.centerY()));
    }
    void drawPath(Path path,Paint p){
        for(float[] point:path.points){
            double radius=Math.hypot(point[0]-cx,point[1]-cy);
            if(Math.abs(radius-r)>RoundProbe.density*1.601f)throw new AssertionError("Radial amplitude "+radius);
        }
        waves.add(new ArrayList<>(path.points));
        marks.add(new Mark("wave",0,0,p.stroke,p.color,p.alpha,r,cx,cy));
    }
}
'''
    # dpf2 is statically imported from AndroidUtilities in the actual Android source.
    source = source.replace('dpf2(', 'RoundProbe.dpf2(')
    probe = '''
public class RoundProbe {
    static float density=1f;
    static float dpf2(float f){return f*density;}
    static void check(boolean b){if(!b)throw new AssertionError();}
    static double radiusAt(ArrayList<float[]> wave,int i,Canvas c){
        float[] p=wave.get(i);
        return Math.hypot(p[0]-c.cx,p[1]-c.cy);
    }
    static double angleAt(ArrayList<float[]> wave,int i,Canvas c){
        float[] p=wave.get(i);
        double angle=Math.toDegrees(Math.atan2(p[1]-c.cy,p[0]-c.cx));
        return angle < -90.0001 ? angle + 360 : angle;
    }
    // Compare fixed-angle points, not a rising progress endpoint. The bright path travels
    // from its first point to its last, while the other segment stays a circular arc.
    static void checkTravelingWave(ArrayList<float[]> before,ArrayList<float[]> after,Canvas c){
        check(before.size()==after.size());
        for(int part=0;part<3;part++){
            int a=before.size()*part/3;
            int b=before.size()*(part+1)/3;
            double change=0;
            for(int i=a;i<b;i++){
                check(Math.abs(angleAt(before,i,c)-angleAt(after,i,c))<.001);
                change=Math.max(change,Math.abs(radiusAt(before,i,c)-radiusAt(after,i,c)));
            }
            check(change>.25);
        }
    }
    public static void main(String[] args) {
        final int accent=0xff739bdf,active=RoundVideoPlaybackProgress.activeColor(accent);
        for(float d:new float[]{1f,1.25f,2.625f,3.5f}){
            density=d;
            RoundVideoPlaybackProgress ring=new RoundVideoPlaybackProgress();View host=new View();Canvas c=new Canvas();
            RectF bounds=new RectF();bounds.set(6*d,6*d,194*d,194*d);c.cx=c.cy=100*d;c.r=94*d;
            ring.draw(c,bounds,.25f,0f,0f,1f,0f,dpf2(.9f),accent,host,false,true);
            check(c.marks.size()==3&&host.redraws==0);
            Canvas.Mark track=c.marks.get(0),rim=c.marks.get(1),fill=c.marks.get(2);
            check(track.type().equals("arc")&&fill.type().equals("arc"));
            check(fill.color()==active&&track.color()!=active&&rim.color()==Color.BLACK);
            check(Math.abs(fill.stroke()-3*d)<.001f);
            check(fill.to()<0&&track.from()>0&&track.to()<270);
            check(track.radius()==fill.radius()&&Math.abs(fill.radius()-94*d)<.01f);
            for(float progress:new float[]{0f,.00001f,.0002f,.01f,.5f,.99f,.99999f,1f,Float.NaN}){
                c.reset();ring.draw(c,bounds,progress,0f,0f,.5f,1f,dpf2(.9f),accent,host,false,true);
                for(Canvas.Mark mark:c.marks)check(mark.alpha()<=128&&mark.stroke()<=5.2f*d+.001f);
            }
            c.reset();ring.draw(c,bounds,.02f,.98f,.7f,1f,1f,dpf2(.9f),accent,host,false,true);
            check(c.marks.size()>=4); // both old and new ring remain during native wrap crossfade
            c.reset();ring.drawThumb(c,194*d,100*d,8*d,.7f,accent);
            check(c.marks.size()==2&&c.marks.get(1).radius()==8*d&&c.marks.get(1).color()==active);
        }
        density=1f;RectF bounds=new RectF();bounds.set(6,6,194,194);
        RoundVideoPlaybackProgress ring=new RoundVideoPlaybackProgress();View host=new View();Canvas c=new Canvas();
        ring.bind(0,123,456);
        for(int i=0;i<20;i++){
            SystemClock.now+=16;c.reset();
            ring.draw(c,bounds,.4f+i*.001f,0,0,1,0,.9f,accent,host,true,true);
        }
        check(c.marks.get(c.marks.size()-1).type().equals("wave")&&host.redraws==20);
        check(c.waves.size()==2); // contrast rim, filled; never the muted track
        check(c.marks.get(0).type().equals("arc")&&c.marks.get(0).color()!=active&&c.marks.get(2).color()==active);
        Canvas.Mark playedTrack=c.marks.get(0);
        ArrayList<float[]> playedFill=c.waves.get(1);
        SystemClock.now+=48;c.reset();
        ring.draw(c,bounds,.419f,0,0,1,0,.9f,accent,host,true,true);
        check(c.waves.size()==2&&c.marks.get(0).equals(playedTrack));
        checkTravelingWave(playedFill,c.waves.get(1),c);
        // Both caps really move radially, while their angular progress is unchanged.
        float startChange=0,endChange=0;
        for(int i=0;i<3;i++){
            SystemClock.now+=48;c.reset();
            ring.draw(c,bounds,.419f,0,0,1,0,.9f,accent,host,true,true);
            check(c.waves.size()==2&&c.marks.get(0).equals(playedTrack));
            int last=playedFill.size()-1;
            startChange=Math.max(startChange,(float)Math.abs(radiusAt(playedFill,0,c)-radiusAt(c.waves.get(1),0,c)));
            endChange=Math.max(endChange,(float)Math.abs(radiusAt(playedFill,last,c)-radiusAt(c.waves.get(1),last,c)));
        }
        check(startChange>.1f&&endChange>.1f);
        for(int i=0;i<50;i++){
            SystemClock.now+=16;c.reset();
            ring.draw(c,bounds,.419f,0,0,1,0,.9f,accent,host,true,true);
        }
        check(c.marks.get(c.marks.size()-1).type().equals("arc")&&host.redraws<70);
        int settled=host.redraws;
        SystemClock.now+=16;c.reset();ring.draw(c,bounds,.419f,0,0,1,0,.9f,accent,host,true,true);
        check(host.redraws==settled);
        SystemClock.now+=16;ring.draw(c,bounds,.42f,0,0,1,0,.9f,accent,host,true,true);
        check(host.redraws==settled+1);
        for(int i=0;i<20;i++){SystemClock.now+=16;ring.draw(c,bounds,.43f+i*.001f,0,0,1,0,.9f,accent,host,true,true);}
        for(int i=0;i<20;i++){SystemClock.now+=16;c.reset();ring.draw(c,bounds,.45f,0,0,1,1,.9f,accent,host,false,true);}
        check(c.marks.get(c.marks.size()-1).type().equals("arc"));
        settled=host.redraws;
        MaterialMotion.on=false;SystemClock.now+=16;c.reset();ring.draw(c,bounds,.46f,0,0,1,0,.9f,accent,host,true,true);
        check(host.redraws==settled&&c.marks.get(c.marks.size()-1).type().equals("arc"));
        MaterialMotion.on=true;host.clip=false;SystemClock.now+=16;c.reset();ring.draw(c,bounds,.47f,0,0,1,0,.9f,accent,host,true,true);
        check(host.redraws==settled);host.clip=true;host.attached=false;
        SystemClock.now+=16;ring.draw(c,bounds,.48f,0,0,1,0,.9f,accent,host,true,true);check(host.redraws==settled);
        host.attached=true;ring.bind(1,111,999);
        c.reset();SystemClock.now+=16;ring.draw(c,bounds,.5f,0,0,1,0,.9f,accent,host,true,true);
        check(c.marks.get(c.marks.size()-1).type().equals("arc"));
        // Recording follows the original duration, not a second clock or a seek target.
        ring.resetMotion();
        for(int i=0;i<20;i++){
            SystemClock.now+=16;c.reset();
            ring.drawRecording(c,bounds,.2f+i*.001f,.5f,accent,host,true);
        }
        check(c.marks.get(c.marks.size()-1).type().equals("wave"));
        for(Canvas.Mark mark:c.marks)check(mark.alpha()<=128);
        check(c.waves.size()==2&&c.marks.get(0).type().equals("arc"));
        Canvas.Mark recordedTrack=c.marks.get(0);
        ArrayList<float[]> recordedFill=c.waves.get(1);
        SystemClock.now+=48;c.reset();
        ring.drawRecording(c,bounds,.2f+19*.001f,.5f,accent,host,true);
        check(c.waves.size()==2&&c.marks.get(0).equals(recordedTrack));
        checkTravelingWave(recordedFill,c.waves.get(1),c);
        settled=host.redraws;c.reset();
        ring.drawRecording(c,bounds,.219f,.5f,accent,host,false);
        check(c.marks.get(c.marks.size()-1).type().equals("arc")&&host.redraws==settled);
        c.reset();ring.drawRecording(c,bounds,.219f,0f,accent,host,true);
        check(c.marks.isEmpty()&&host.redraws==settled);
        MaterialMotion.on=false;c.reset();
        ring.drawRecording(c,bounds,.22f,1f,accent,host,true);
        check(c.marks.get(c.marks.size()-1).type().equals("arc")&&host.redraws==settled);

        // Header mini-player: theme ink without rim, only the elapsed segment waves.
        MaterialMotion.on=true;
        for(float d:new float[]{1f, 2.625f, 3.5f}){
            density=d; bounds.set(85.5f*d,85.5f*d,114.5f*d,114.5f*d);
            c.cx=c.cy=100*d;c.r=14.5f*d;
            ring.resetMotion();
            for(int i=0;i<20;i++){
                SystemClock.now+=16;c.reset();
                ring.drawCompact(c,bounds,.55f+i*.001f,1f,accent,host,true);
            }
            check(c.marks.size()==2&&c.waves.size()==1);
            check(c.marks.get(0).type().equals("arc")&&c.marks.get(0).alpha()==59);
            check(c.marks.get(1).type().equals("wave")&&c.marks.get(1).color()==accent);
            check(Math.abs(c.marks.get(1).stroke()-2.2f*d)<.001f);
            Canvas.Mark compactTrack=c.marks.get(0);
            ArrayList<float[]> compactFill=c.waves.get(0);
            SystemClock.now+=48;c.reset();
            ring.drawCompact(c,bounds,.55f+19*.001f,1f,accent,host,true);
            check(c.marks.get(0).equals(compactTrack));
            checkTravelingWave(compactFill,c.waves.get(0),c);
            SystemClock.now+=16;c.reset();
            ring.drawCompact(c,bounds,1f,1f,accent,host,false);
            check(c.marks.size()==1&&c.waves.size()==1);
            int lobes=0;boolean previous=radiusAt(c.waves.get(0),0,c)>c.r;
            for(int k=1;k<c.waves.get(0).size();k++){
                boolean positive=radiusAt(c.waves.get(0),k,c)>c.r;
                if(positive&&!previous)lobes++;
                previous=positive;
            }
            check(lobes>=7&&lobes<=8);
            for(int i=0;i<20;i++){
                SystemClock.now+=16;c.reset();
                ring.drawCompact(c,bounds,1f,1f,accent,host,false);
            }
            check(c.marks.size()==1&&c.marks.get(0).type().equals("circle")&&c.marks.get(0).alpha()==255);
            settled=host.redraws;
            SystemClock.now+=16;ring.drawCompact(c,bounds,1f,1f,accent,host,false);
            check(host.redraws==settled);
            for(int i=0;i<20;i++){
                SystemClock.now+=16;c.reset();
                ring.drawCompact(c,bounds,.35f+i*.001f,1f,accent,host,true);
            }
            SystemClock.now+=16;c.reset();
            ring.drawCompact(c,bounds,.369f,1f,accent,host,false);
            check(c.waves.size()==1); // pause does not snap flat
            for(int i=0;i<20;i++){
                SystemClock.now+=16;c.reset();ring.drawCompact(c,bounds,.369f,1f,accent,host,false);
            }
            check(c.marks.size()==2&&c.waves.isEmpty());
            settled=host.redraws;host.shown=false;
            SystemClock.now+=16;ring.drawCompact(c,bounds,.4f,1f,accent,host,true);
            check(host.redraws==settled);host.shown=true;
            MaterialMotion.on=false;c.reset();
            ring.drawCompact(c,bounds,.4f,1f,accent,host,true);
            check(host.redraws==settled&&c.waves.isEmpty());MaterialMotion.on=true;
        }
    }
}
'''
    path = tmp_path / 'RoundProbe.java'
    path.write_text(fakes + source + probe)
    subprocess.run(['javac', str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'RoundProbe'], check=True)
