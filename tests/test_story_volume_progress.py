"""Story volume follows the real duration line bounds, colors and motion."""
from pathlib import Path
import shutil
import subprocess
import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram/ui/Stories'
VOLUME = (ROOT / 'StoriesVolumeControl.java').read_text()
LINES = (ROOT / 'StoryLinesDrawable.java').read_text()
VIEWER = (ROOT / 'StoryViewer.java').read_text()


def test_actual_volume_and_story_line_entrypoints_share_geometry():
    assert 'final int side = horizontalInset(material)' in LINES
    assert 'StoryLinesDrawable.horizontalInset(useMaterial)' in java_block(VOLUME, 'void alignTo(')
    assert 'volumeControl.alignTo(peerStoriesView)' in VIEWER
    assert 'StoriesVolumeControl(context, resourcesProvider)' in VIEWER
    assert 'StoriesVolumeControl.HEIGHT_DP, Gravity.TOP' in VIEWER
    assert 'ExpressiveStyle.media(resourcesProvider)' in VOLUME
    assert 'ExpressiveStyle.mix(tones.surface, tones.primary, .40f)' in VOLUME
    draw = java_block(VOLUME, 'protected void onDraw(')
    assert 'volumeProgress.set(currentProgress)' in draw
    assert 'progressToVisible.set(isVisible ? 1 : 0)' in draw
    assert 'drawVolume(canvas, storyLeft, storyRight, progress, alpha, material' in draw
    assert 'waveAmount' not in VOLUME and 'drawPath(' not in VOLUME
    assert 'canvas.drawRoundRect(segment, radius, radius, paint)' in VOLUME
    assert 'volumeControl.onKeyDown(event.getKeyCode(), event)' in VIEWER
    assert 'volumeControl.unmute()' in VIEWER
    assert 'audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, currentVolume, 0)' in VOLUME
    assert 'AndroidUtilities.runOnUIThread(hideRunnable, 2000)' in VOLUME


@pytest.mark.skipif(not shutil.which('javac'), reason='JDK required')
def test_real_endpoint_mapping_and_renderer(tmp_path):
    methods = '\n'.join(java_block(VOLUME, sig) for sig in (
        'void alignTo(', 'private static boolean mapStoryEdges(', 'private static float clamp01(',
        'private void drawVolume(', 'private void drawSegment('
    ))
    inset = java_block(LINES, 'static int horizontalInset(')
    fixture = '''
import java.util.ArrayList;
class StoryVolumeProbe {
    static float density=1f;
    static int dp(float d){return (int)Math.ceil(d*density);}
    static float dpf2(float d){return d*density;}
    interface ViewParent{}
    static class Matrix{
        float scale=1,tx=0,ty=0;
        void mapPoints(float[] p){for(int i=0;i<p.length;i+=2){p[i]=p[i]*scale+tx;p[i+1]=p[i+1]*scale+ty;}}
    }
    static class View implements ViewParent{
        ViewParent parent;int left,top,scrollX,scrollY,width;Matrix matrix=new Matrix();
        int getLeft(){return left;}int getTop(){return top;}
        int getScrollX(){return scrollX;}int getScrollY(){return scrollY;}
        int getMeasuredWidth(){return width;}
        Matrix getMatrix(){return matrix;}ViewParent getParent(){return parent;}
    }
    static class PeerStoriesView {
        View storyContainer=new View(); boolean material=true;
        boolean useMaterialStoryLayout(){return material;}
    }
    static class StoryLinesDrawable{
''' + inset + '''
    }
    static class Color {static final int WHITE=0xffffffff;}
    static class Paint {
        enum Style{FILL,STROKE} enum Cap{ROUND} enum Join{ROUND}
        int color,alpha;float stroke;
        void setColor(int c){color=c;}void setAlpha(int a){alpha=a;}
        void setStyle(Style s){}void setStrokeWidth(float f){stroke=f;}
        void setStrokeCap(Cap c){}void setStrokeJoin(Join j){}
    }
    static class RectF{
        float l,t,r,b;void set(float l,float t,float r,float b){this.l=l;this.t=t;this.r=r;this.b=b;}
    }
    record Mark(float left,float right,int color,int alpha,boolean dot){}
    static class Canvas {
        float origin,scale=1;ArrayList<Mark> marks=new ArrayList<>();
        int save(){return 1;}
        void restoreToCount(int save){origin=0;scale=1;}
        void translate(float x,float y){origin=x;}
        void scale(float x,float y){scale=x;}
        void clear(){marks.clear();}
        void add(float l,float r,Paint p,boolean dot){
            float a=origin+scale*l,b=origin+scale*r;
            marks.add(new Mark(Math.min(a,b),Math.max(a,b),p.color,p.alpha,dot));
        }
        void drawRoundRect(RectF r,float rx,float ry,Paint p){check(r.l<r.r);add(r.l,r.r,p,false);}
        void drawCircle(float x,float y,float radius,Paint p){check(radius>0);add(x-radius,x+radius,p,true);}
    }
    final float[] storyEdges=new float[4];
    final Paint paint=new Paint();final RectF segment=new RectF();
    final int accent=0xffbbcaff,track=0xff405060;
    View parent=new View();boolean material,hasStoryBounds;float storyLeft,storyRight,translationY;
    ViewParent getParent(){return parent;}float getX(){return 0;}int getTop(){return 0;}
    int getMeasuredHeight(){return dp(7);}void setTranslationY(float y){translationY=y;}
    void invalidate(){}
''' + methods + '''
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void near(float a,float b){if(Math.abs(a-b)>.01f)throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        for(float d:new float[]{1f,1.25f,2.625f,3.5f}){
            density=d;
            StoryVolumeProbe p=new StoryVolumeProbe();PeerStoriesView peer=new PeerStoriesView();
            View page=new View(),pager=new View();
            peer.storyContainer.parent=page;page.parent=pager;pager.parent=p.parent;
            peer.storyContainer.left=dp(8);peer.storyContainer.top=dp(20);peer.storyContainer.width=dp(344);
            p.alignTo(peer);
            near(p.storyLeft,dp(8)+dp(12));near(p.storyRight,dp(8)+dp(344)-dp(12));
            near(p.translationY,dp(20)-dp(7)-dp(2));
            // Narrow centered pager, horizontal scrolling and self-view scale.
            pager.left=dp(30);pager.top=dp(10);pager.matrix.scale=.8f;
            pager.matrix.tx=dp(4);pager.scrollX=dp(300);page.left=dp(300);
            p.alignTo(peer);
            near(p.storyLeft,(dp(8)+dp(12))*.8f+dp(30)+dp(4));
            near(p.storyRight,(dp(8)+dp(344)-dp(12))*.8f+dp(30)+dp(4));
            near(p.translationY,dp(20)*.8f+dp(10)-dp(7)-dp(2));
            float l=p.storyLeft,r=p.storyRight;
            Canvas canvas=new Canvas();
            p.drawVolume(canvas,l,r,.5f,.5f,true,false);
            check(canvas.marks.size()==3);
            Mark remain=canvas.marks.get(0),fill=canvas.marks.get(1);
            near(fill.left(),l);near(remain.right(),r);near(remain.left()-fill.right(),dpf2(4.5f));
            check(fill.color()==p.accent&&remain.color()==p.track&&fill.alpha()==128);
            Mark stop=canvas.marks.get(2);
            check(stop.dot()&&stop.color()==p.accent&&stop.alpha()==128);
            near(stop.right(),r);near(stop.right()-stop.left(),dpf2(4.5f));
            canvas.clear();p.drawVolume(canvas,l,r,.5f,1,true,true);
            check(canvas.marks.size()==3);
            near(canvas.marks.get(1).right(),r);near(canvas.marks.get(0).left(),l);
            check(canvas.marks.get(2).dot());near(canvas.marks.get(2).left(),l);
            for(float progress:new float[]{0f,1f}){
                canvas.clear();p.drawVolume(canvas,l,r,progress,1,true,false);
                check(canvas.marks.size()==(progress==0?2:1));
                near(canvas.marks.get(0).left(),l);near(canvas.marks.get(0).right(),r);
                check(canvas.marks.get(0).color()==(progress==0?p.track:p.accent));
                if(progress==0)check(canvas.marks.get(1).dot());
            }
            for(int step=1;step<100;step++){
                float level=step/100f;
                canvas.clear();p.drawVolume(canvas,l,r,level,1,true,false);
                check(canvas.marks.size()==3&&canvas.marks.get(2).dot());
                near(canvas.marks.get(0).right(),r);near(canvas.marks.get(1).left(),l);
                near(canvas.marks.get(2).right(),r);
                check(canvas.marks.get(2).left()>=canvas.marks.get(0).left()-.01f);
                near((canvas.marks.get(0).left()+canvas.marks.get(1).right())/2,l+(r-l)*level);
            }
            peer.material=false;p.alignTo(peer);
            near(p.storyLeft,(dp(8)+dp(5))*.8f+dp(30)+dp(4));
            canvas.clear();p.drawVolume(canvas,p.storyLeft,p.storyRight,.5f,1,false,false);
            check(canvas.marks.size()==1&&canvas.marks.get(0).color()==Color.WHITE);
            p.alignTo(null);check(!p.hasStoryBounds);
        }
    }
}
'''
    path = tmp_path / 'StoryVolumeProbe.java'
    path.write_text(fixture)
    subprocess.run(['javac', str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'StoryVolumeProbe'], check=True)
