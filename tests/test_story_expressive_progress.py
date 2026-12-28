"""The real Material progress renderer and its playback/visibility gates."""
from pathlib import Path
import shutil
import subprocess

import pytest

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui/Stories'
LINES = (ROOT / 'StoryLinesDrawable.java').read_text()
PEER = (ROOT / 'PeerStoriesView.java').read_text()
VIEWER = (ROOT / 'StoryViewer.java').read_text()


def test_story_progress_entrypoint_and_classic_fallback():
    assert 'if (material) {\n            drawMaterial(' in LINES
    assert 'selectedBarPaint.setAlpha' in LINES  # original classic rendering
    assert 'bufferingProgress += 16 / 600f' in LINES
    assert 'isActive && !paused && !isLongPressed && !buffering && !isCaptionPartVisible' in PEER
    assert 'playerSharedScope.firstFrameRendered && playerSharedScope.player.isPlaying()' in PEER
    assert 'isActive && storyViewer.isShown(), this, storyTones.primary' in PEER
    assert 'drawMaterial(canvas, fullWidth, side, index, progress, count, alpha * hideInterfaceAlpha' in LINES
    assert 'peerView.useMaterialStoryLayout() && LocaleController.isRTL ? -1f : 1f' in VIEWER
    assert 'player.seek(direction * (x - lastTouchX) / dp(220), videoDuration)' in VIEWER


def test_draw_material_progress_and_motion(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    source = LINES[LINES.index('    private final Paint materialPaint'):LINES.index('    public void draw(')]
    fixture = '''
import java.util.ArrayList;
class StoryProgressProbe {
    static float density=1f;
    static float dpf2(float f){return f*density;}
    static class SystemClock{static long now=100;static long uptimeMillis(){return now;}}
    static class MaterialMotion{static boolean on=true;static boolean enabled(){return on;}}
    static class LocaleController{static boolean isRTL;}
    static class Utilities{static float clamp(float x,float max,float min){return Math.max(min,Math.min(x,max));}}
    static class AndroidUtilities{static float lerp(float a,float b,float t){return a+(b-a)*t;}}
    static class View{
        boolean attached=true,shown=true;int redraws;
        boolean isAttachedToWindow(){return attached;}boolean isShown(){return shown;}
        void postInvalidateOnAnimation(){redraws++;}
    }
    static class Paint {
        static final int ANTI_ALIAS_FLAG=1;
        enum Style{STROKE} enum Cap{ROUND} enum Join{ROUND}
        int color,alpha;float stroke;
        Paint(int flags){}
        void setColor(int color){this.color=color;}int getColor(){return color;}
        void setAlpha(int alpha){this.alpha=alpha;}int getAlpha(){return alpha;}
        void setStyle(Style style){}void setStrokeCap(Cap cap){}void setStrokeJoin(Join join){}
        void setStrokeWidth(float width){stroke=width;}
    }
    static class Path{
        ArrayList<float[]> points=new ArrayList<>();
        void rewind(){points.clear();}
        void moveTo(float x,float y){points.add(new float[]{x,y});}
        void lineTo(float x,float y){points.add(new float[]{x,y});}
    }
    static class RectF{
        float l,t,r,b;
        void set(float l,float t,float r,float b){this.l=l;this.t=t;this.r=r;this.b=b;}
    }
    record Mark(float left,float right,float height,int color,int alpha,boolean path){}
    static class Canvas{
        int depth;float origin,scale=1;
        ArrayList<Mark> marks=new ArrayList<>();
        void reset(){marks.clear();origin=0;scale=1;depth=0;}
        int save(){return ++depth;}
        void restoreToCount(int count){check(depth==count);depth--;origin=0;scale=1;}
        void translate(float x,float y){origin=x;}
        void scale(float x,float y){scale=x;}
        void add(float l,float r,float h,Paint p,boolean path){
            float a=origin+scale*l,b=origin+scale*r;
            marks.add(new Mark(Math.min(a,b),Math.max(a,b),h,p.color,p.alpha,path));
        }
        void drawRoundRect(RectF rect,float rx,float ry,Paint p){
            check(rx>=0&&ry>=0&&rect.r>rect.l&&rect.b>rect.t);
            add(rect.l,rect.r,rect.b-rect.t,p,false);
        }
        void drawPath(Path path,Paint p){
            float[] first=path.points.get(0),last=path.points.get(path.points.size()-1);
            check(first[1]==last[1]);
            for(float[] point:path.points)check(Math.abs(point[1]-first[1])<=dpf2(.901f));
            add(first[0]-p.stroke/2,last[0]+p.stroke/2,p.stroke,p,true);
        }
    }
''' + source + '''
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        final int ACCENT=0xff99bbff,MUTED=0xff465068;
        for(float d:new float[]{1f,1.25f,2.625f,3.5f}){
            density=d;
            StoryProgressProbe renderer=new StoryProgressProbe();Canvas c=new Canvas();View v=new View();
            int screen=Math.round(360*d),side=Math.round(12*d);
            renderer.drawMaterial(c,screen,side,1,.5f,3,1f,0f,false,true,v,ACCENT,MUTED);
            check(c.marks.size()==4&&v.redraws==0);
            Mark viewed=c.marks.get(0),remain=c.marks.get(1),fill=c.marks.get(2),future=c.marks.get(3);
            check(viewed.color==ACCENT&&fill.color==ACCENT&&remain.color==MUTED&&future.color==MUTED);
            check(Math.abs(viewed.height-dpf2(3.5f))<.001f&&Math.abs(fill.height-dpf2(4.5f))<.001f);
            check(Math.abs(remain.left-fill.right-dpf2(2))<.001f);
            check(Math.abs(viewed.left-side)<.001f&&Math.abs(future.right-screen+side)<.01f);
            LocaleController.isRTL=true;c.reset();
            renderer.drawMaterial(c,screen,side,1,.5f,3,.5f,0f,false,true,v,ACCENT,MUTED);
            check(Math.abs(c.marks.get(0).right-(screen-side))<.01f);
            check(c.marks.get(2).left>c.marks.get(1).right&&c.marks.get(2).alpha==128&&c.depth==0);
            LocaleController.isRTL=false;
            for(int count:new int[]{1,3,50,100,1000,10000}){
                c.reset();
                renderer.drawMaterial(c,screen,side,count/2,.5f,count,1f,0f,false,true,v,ACCENT,MUTED);
                check(c.marks.size()==count+1);
                for(Mark mark:c.marks)check(mark.right>mark.left&&mark.left>=side-.01f&&mark.right<=screen-side+.01f);
            }
            c.reset();
            renderer.drawMaterial(c,screen,side,1,.5f,3,1f,1f,false,true,v,ACCENT,MUTED);
            check(c.marks.size()==2&&c.marks.get(1).left==side&&c.marks.get(0).right==screen-side);
            c.reset();renderer.drawMaterial(c,screen,side,0,0f,1,1f,0f,false,true,v,ACCENT,MUTED);
            check(c.marks.size()==1&&c.marks.get(0).color==MUTED);c.reset();
            renderer.drawMaterial(c,screen,side,0,1f,1,1f,0f,false,true,v,ACCENT,MUTED);
            check(c.marks.size()==1&&c.marks.get(0).color==ACCENT);
        }
        density=1f;
        StoryProgressProbe p=new StoryProgressProbe();Canvas c=new Canvas();View v=new View();
        for(int i=0;i<15;i++){
            SystemClock.now+=16;c.reset();
            p.drawMaterial(c,360,12,0,.7f,1,1f,0f,true,true,v,ACCENT,MUTED);
        }
        check(p.waveAmount==1f&&p.wavePhase>0f&&c.marks.get(1).path&&v.redraws==15);
        float phase=p.wavePhase;int redraws=v.redraws;
        for(int i=0;i<20;i++){
            SystemClock.now+=16;c.reset();
            p.drawMaterial(c,360,12,0,.7f,1,1f,0f,false,true,v,ACCENT,MUTED);
        }
        check(p.wavePhase==phase&&p.waveAmount==0f&&!c.marks.get(1).path&&v.redraws>redraws&&v.redraws<redraws+20);
        redraws=v.redraws;
        SystemClock.now+=100;c.reset();p.drawMaterial(c,360,12,0,.7f,1,1f,0f,true,false,v,ACCENT,MUTED);
        check(v.redraws==redraws&&p.wavePhase==0f);
        MaterialMotion.on=false;
        SystemClock.now+=100;c.reset();p.drawMaterial(c,360,12,0,.7f,1,1f,0f,true,true,v,ACCENT,MUTED);
        check(v.redraws==redraws&&p.waveAmount==0f&&!c.marks.get(1).path);
    }
}
'''
    path = tmp_path / 'StoryProgressProbe.java'
    path.write_text(fixture)
    subprocess.run(['javac', str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'StoryProgressProbe'], check=True)
