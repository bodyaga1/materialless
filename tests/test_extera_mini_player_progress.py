"""Real exteraGram mini-player draw path; deterministic Canvas and spring boundary probes."""
from pathlib import Path
import shutil
import subprocess
import pytest

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
SOURCE = (ROOT / "app/exteraless/player/ExteraMiniPlayerProgress.java").read_text()


@pytest.mark.skipif(not shutil.which("javac"), reason="JDK required")
def test_upstream_geometry_phase_reset_and_motion_contract(tmp_path):
    source = SOURCE[SOURCE.index("public final class ExteraMiniPlayerProgress"):].replace(
        "public final class ExteraMiniPlayerProgress", "class ExteraMiniPlayerProgress"
    ).replace("dpf2(", "ExteraProbe.dpf2(")
    assert "Copyright @exteraGram, 2022-2026" in SOURCE
    assert "b4d852f48f2734a0bee1a74a0939be621612262a" in SOURCE
    fakes = """
import java.util.ArrayList;
class Color {static int alpha(int c){return c>>>24;}}
class ColorUtils {static int setAlphaComponent(int c,int a){return (c&0xffffff)|(a<<24);}}
class Utilities {static float clamp01(float x){return Float.isNaN(x)?0:Math.min(1,Math.max(0,x));}}
class SystemClock {static long now=100; static long uptimeMillis(){return now;}}
class AnimationUtils {static long currentAnimationTimeMillis(){return SystemClock.now;}}
class MaterialMotion {static boolean enabled=true;static boolean enabled(){return enabled;}}
class View {
    static final int VISIBLE=0;
    boolean attached=true,shown=true;
    int visibility=0,invalidates,delayed,frames,window=0;
    float alpha=1;
    boolean isAttachedToWindow(){return attached;}boolean isShown(){return shown;}
    int getWindowVisibility(){return window;}int getVisibility(){return visibility;}
    int getWidth(){return Math.round(40*ExteraProbe.density);}int getHeight(){return Math.round(36*ExteraProbe.density);}
    float getX(){return 100*ExteraProbe.density;}float getY(){return 10*ExteraProbe.density;}
    float getAlpha(){return alpha;}
    void invalidate(){invalidates++;}void postInvalidateOnAnimation(){frames++;}
    void postInvalidateDelayed(long delay){if(delay<0||delay>10)throw new AssertionError();delayed++;}
}
class FloatValueHolder {FloatValueHolder(float f){}}
class SpringForce {
    float stiffness,damping,target;
    SpringForce(float f){target=f;}
    SpringForce setDampingRatio(float f){damping=f;return this;}
    SpringForce setStiffness(float f){stiffness=f;return this;}
    SpringForce setFinalPosition(float f){target=f;return this;}
}
class SpringAnimation {
    interface Update {void run(SpringAnimation spring,float value,float velocity);}
    static SpringAnimation last;
    float min,start;SpringForce force;Update update;boolean running;
    SpringAnimation(FloatValueHolder holder){last=this;}
    void setMinimumVisibleChange(float f){min=f;}
    void setSpring(SpringForce f){force=f;}
    SpringForce getSpring(){return force;}
    void addUpdateListener(Update u){update=u;}
    void cancel(){running=false;}
    void setStartValue(float f){start=f;}
    void start(){running=true;}
    void advance(float f){if(!running)throw new AssertionError();update.run(this,f,0);}
}
class Paint {
    static final int ANTI_ALIAS_FLAG=1;
    enum Style{STROKE} enum Cap{ROUND} enum Join{ROUND}
    Paint(int f){}float width;int color;
    void setStyle(Style s){}void setStrokeCap(Cap c){}void setStrokeJoin(Join j){}
    void setStrokeWidth(float f){width=f;}void setColor(int c){color=c;}
}
class RectF {float l,t,r,b;void set(float l,float t,float r,float b){this.l=l;this.t=t;this.r=r;this.b=b;}}
class Path{
    ArrayList<float[]> points=new ArrayList<>();
    void rewind(){points.clear();}
    void moveTo(float x,float y){points.add(new float[]{x,y});}
    void lineTo(float x,float y){points.add(new float[]{x,y});}
}
class Canvas {
    record Arc(float start,float sweep,float radius,float stroke,int color){}
    ArrayList<Arc> arcs=new ArrayList<>();ArrayList<float[]> wave;
    void clear(){arcs.clear();wave=null;}
    void drawArc(RectF r,float start,float sweep,boolean center,Paint p){
        arcs.add(new Arc(start,sweep,(r.r-r.l)/2,p.width,p.color));
    }
    void drawPath(Path p,Paint ink){wave=new ArrayList<>(p.points);}
}
"""
    probe = """
public class ExteraProbe {
    static float density=1f;
    static float dpf2(float f){return f*density;}
    static void check(boolean b){if(!b)throw new AssertionError();}
    static void near(double a,double b){if(Math.abs(a-b)>.002)throw new AssertionError(a+" != "+b);}
    static void compareWave(Canvas c,View button,float p,float factor,float phase){
        float radius=15*density,length=(float)(2*Math.PI*radius)*p;
        int count=Math.max(2,(int)Math.ceil(length/density));
        check(c.wave.size()==count+1);
        float cx=button.getX()+button.getWidth()/2f,cy=button.getY()+button.getHeight()/2f;
        for(int i=0;i<=count;i++){
            float arc=length*i/count;
            double angle=-Math.PI/2+arc/radius;
            float r=radius+density*factor*(float)Math.sin(arc/(11*density)*2*Math.PI+phase);
            near(c.wave.get(i)[0],cx+r*Math.cos(angle));
            near(c.wave.get(i)[1],cy+r*Math.sin(angle));
        }
    }
    public static void main(String[] args){
        for(float d:new float[]{1,1.25f,2.625f,3.5f}){
            density=d;View host=new View(),button=new View();Canvas c=new Canvas();
            ExteraMiniPlayerProgress ring=new ExteraMiniPlayerProgress(host);
            SpringAnimation spring=SpringAnimation.last;
            near(spring.force.stiffness,380);near(spring.force.damping,1);near(spring.min,1f/500);
            ring.bind(0,123);
            final int accent=0xffddddff;
            ring.drawProgress(c,button,.55f,accent,true);
            check(c.arcs.size()==1&&c.wave!=null);
            Canvas.Arc track=c.arcs.get(0);
            float gap=(2*d+2.5f*d)/(float)(2*Math.PI*15*d)*360;
            near(track.start(),-90+360*.55f+gap);near(track.sweep(),360*(1-.55f)-2*gap);
            near(track.radius(),15*d);near(track.stroke(),2.5f*d);
            check(Color.alpha(track.color())==76);
            compareWave(c,button,.55f,1,0);
            c.clear();SystemClock.now+=100;
            ring.drawProgress(c,button,.55f,accent,true);
            float phase=.1f*7/11*2*(float)Math.PI;
            compareWave(c,button,.55f,1,phase);
            c.clear();SystemClock.now+=16;ring.drawProgress(c,button,.55f,accent,false);
            check(spring.running);near(spring.start,1);near(spring.force.target,0);
            spring.advance(.5f);c.clear();
            ring.drawProgress(c,button,.55f,accent,false);compareWave(c,button,.55f,.5f,phase);
            spring.advance(0);c.clear();
            ring.drawProgress(c,button,.55f,accent,false);check(c.wave==null&&c.arcs.size()==2);
            near(c.arcs.get(1).sweep(),360*.55f);
            c.clear();ring.drawProgress(c,button,1f,accent,false);
            check(c.wave==null&&c.arcs.size()==1);near(c.arcs.get(0).sweep(),360);
            // Upstream cubic reset from 100% to 0; after 200ms the previous arc is 1/8.
            c.clear();SystemClock.now+=16;ring.drawProgress(c,button,0f,accent,false);
            near(c.arcs.get(0).sweep(),360);
            c.clear();SystemClock.now+=200;ring.drawProgress(c,button,0f,accent,false);
            near(c.arcs.get(1).sweep(),45);
            c.clear();SystemClock.now+=200;ring.drawProgress(c,button,0f,accent,false);
            check(c.arcs.size()==1);near(c.arcs.get(0).sweep(),360);check(Color.alpha(c.arcs.get(0).color())==76);
            ring.bind(1,123);c.clear();ring.drawProgress(c,button,.99f,accent,true);
            // Ramp near the end is 0.1 of normal amplitude. Threshold is in pixels as upstream.
            if(d*.1f<.25f)check(c.wave==null);else compareWave(c,button,.99f,.1f,0);
            MaterialMotion.enabled=false;c.clear();int delayed=host.delayed;
            ring.drawProgress(c,button,.4f,accent,true);check(c.wave==null&&host.delayed==delayed);
            check(!spring.running);
            MaterialMotion.enabled=true;ring.resetMotion();c.clear();host.shown=false;
            ring.drawProgress(c,button,.5f,accent,true);check(c.wave==null&&!spring.running);
            host.shown=true;
        }
    }
}
"""
    path = tmp_path / "ExteraProbe.java"
    path.write_text(fakes + source + probe)
    subprocess.run(["javac", str(path)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "ExteraProbe"], check=True)
