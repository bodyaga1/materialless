"""Profile-cover geometry, frame/sensor visibility and the real host bindings."""
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
SRC = JAVA / "app/exteraless/settingslist"


def test_live_cover_hosts_reuse_renderer_and_respect_native_profile():
    expressive = (SRC / "ExpressiveProfile.java").read_text()
    cover = java_block(expressive, "public final class CoverArt extends View")
    drawing = java_block(cover, "@Override protected void onDraw(")
    assert "!coverArtVisible(personalized)" in drawing
    assert "liveMotion.setEnabled(active && coverArtVisible(personalized))" in drawing
    assert "drawLiveCover(canvas, cardWidth, available, personalized" in drawing
    assert "liveArt.drawStyle(canvas, studioStyle," in expressive
    assert "hasLiveCover() ? MATCH_PARENT : dp(144)" in cover
    preview = (SRC / "ProfileStudioPreview.java").read_text()
    assert "liveMotion.setEnabled(renderer.coverArtVisible(personalized()))" in preview
    assert "renderer.drawLiveCover(canvas, w, h, personalized()" in preview
    assert "renderer.drawHeader(canvas, w, 0, h, time, liveMotion.x(), liveMotion.y())" in preview
    assert "if (!visible) hero.stopCoverMotion();" in preview
    settings = (SRC / "ExpressiveSettings.java").read_text()
    assert settings.index("cardSurface.addView(liveCover") < settings.index("cardSurface.addView(profilePattern")
    assert "ProfileStudioSettings.read(account, user.id)" in settings
    assert "art.drawStyle(canvas, style," in settings
    assert "renderer.coverArtVisible(peer)" in settings
    assert "ProfileStudioStyle.coverMask(style) != (1 << ProfileStudioStyle.COVER_DEFAULT)" in settings
    assert "renderer.drawOrnament(canvas, getWidth(), getHeight(), nativeColor, motion.time())" in settings
    assert "renderer.drawWash(canvas, getWidth(), 0, getHeight(), nativeColor, base, ink)" in settings
    assert "drawOrnament(canvas, cardWidth, available, peer, hasLiveCover() ? liveMotion.time()" in drawing
    assert "renderer.drawOrnament(canvas, w, h, nativeColor != null, time)" in preview
    assert "setVisibility(show ? VISIBLE : GONE)" in settings
    activity = (JAVA / "org/telegram/ui/SettingsActivity.java").read_text()
    assert "expressive.setCoverActive(false)" in java_block(activity, "public void onPause()")
    assert "expressive.setCoverActive(true)" in java_block(activity, "public void onResume()")
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    assert "expressiveProfile.cover.setPersonalized(customized)" in profile


@pytest.mark.skipif(not shutil.which("java"), reason="JDK required")
def test_actual_live_cover_renderer_and_motion_lifecycle(tmp_path):
    renderer = "\n".join(line for line in (SRC / "LiveProfileCover.java").read_text().splitlines()
                         if not line.startswith(("package ", "import ")))
    style = (SRC / "ProfileStudioStyle.java").read_text().replace(
        "package app.exteraless.settingslist;", "").replace("public final class ProfileStudioStyle", "final class ProfileStudioStyle")
    probe = tmp_path / "LiveCoverProbe.java"
    probe.write_text('''
class LiveCoverProbe {
    static void yes(boolean value, String label) { if(!value) throw new AssertionError(label); }
    static String render(LiveProfileCover art,int cover,long time,float dx,float dy,boolean peer) {
        Canvas c=new Canvas();
        art.draw(c, cover, 380, 240, 0xff161622, Color.WHITE, peer, time,dx,dy);
        yes(c.depth==0 && c.draws>0, "non-empty balanced drawing");
        return c.ops.toString();
    }
    public static void main(String[] args) {
        LiveProfileCover art=new LiveProfileCover();
        java.util.Set<String> views=new java.util.HashSet<>();
        for(int cover=4;cover<8;cover++) {
            String start=render(art,cover,0,0,0,false);
            views.add(start);
            yes(start.equals(render(art,cover,48000,0,0,false)), "seamless cycle");
            yes(start.equals(render(art,cover,0,0,0,false)), "deterministic static fallback");
            yes(!start.equals(render(art,cover,9000,0,0,false)),"moving field");
            yes(!start.equals(render(art,cover,0,.8f,-.5f,false)),"tilt changes art");
            yes(!start.equals(render(art,cover,0,0,0,true)), "native color treatment");
        }
        yes(views.size()==4, "distinct cover art");
        for (int first=4;first<8;first++) for (int second=4;second<8;second++) if(first!=second) {
            int single=ProfileStudioStyle.pack(first,0,0,false);
            int pair=ProfileStudioStyle.toggleLiveCover(single,second);
            Canvas a=new Canvas(), b=new Canvas(), c=new Canvas();
            art.draw(a,first,380,240,0xff161622,Color.WHITE,false,0,0,0);
            art.draw(b,second,380,240,0xff161622,Color.WHITE,false,0,0,0);
            art.drawStyle(c,pair,380,240,0xff161622,Color.WHITE,false,0,0,0);
            yes(c.depth==0 && c.draws==a.draws+b.draws, "both effects render, canvas balanced");
            Canvas again=new Canvas(), moving=new Canvas(), peer=new Canvas();
            art.drawStyle(again,pair,380,240,0xff161622,Color.WHITE,false,48000,0,0);
            art.drawStyle(moving,pair,380,240,0xff161622,Color.WHITE,false,9000,.5f,-.2f);
            art.drawStyle(peer,pair,380,240,0xff161622,Color.WHITE,true,0,0,0);
            yes(c.ops.toString().equals(again.ops.toString()),"dual static/loop pose deterministic");
            yes(!c.ops.toString().equals(moving.ops.toString()) && !c.ops.toString().equals(peer.ops.toString()),
                "dual tilt/clock and native color treatment");
            Canvas reset=new Canvas();
            art.drawStyle(reset,single,380,240,0xff161622,Color.WHITE,false,0,0,0);
            yes(reset.ops.toString().equals(a.ops.toString()),"single cover unchanged after pair");
        }
        int all=ProfileStudioStyle.DEFAULT, expectedDraws=0;
        for(int i=1;i<8;i++) all=ProfileStudioStyle.toggleCover(all,i);
        for(int i=4;i<8;i++) {
            Canvas layer=new Canvas();
            art.draw(layer,i,380,240,0xff161622,Color.WHITE,false,0,0,0);
            expectedDraws+=layer.draws;
        }
        Canvas combined=new Canvas(), again=new Canvas(), moving=new Canvas();
        art.drawStyle(combined,all,380,240,0xff161622,Color.WHITE,false,0,0,0);
        art.drawStyle(again,all,380,240,0xff161622,Color.WHITE,false,48000,0,0);
        art.drawStyle(moving,all,380,240,0xff161622,Color.WHITE,false,12000,.4f,.3f);
        yes(combined.draws==expectedDraws && combined.depth==0,"four independent live effects");
        yes(combined.ops.toString().equals(again.ops.toString()) &&
            !combined.ops.toString().equals(moving.ops.toString()),"all layers share seamless clock");
        View host=new View();
        LiveProfileCover.Motion motion=new LiveProfileCover.Motion(host);
        motion.setEnabled(true);
        yes(host.manager.starts==1 && host.pending!=null && host.observer.listener==motion,"visible starts once");
        motion.setEnabled(true);
        yes(host.manager.starts==1, "no repeat registration");
        SensorEvent event=new SensorEvent(7, -7);
        motion.onSensorChanged(event);
        yes(motion.x()<0 && motion.x()>-1 && motion.y()<0 && motion.y()>-1, "filtered tilt");
        SystemClock.now+=32;
        host.runFrame();
        yes(motion.time()==32 && host.pending!=null,"clock advances");
        host.inViewport=false;
        host.observer.listener.onPreDraw();
        yes(host.manager.stops==1 && host.pending==null && motion.time()==0 && motion.x()==0,"scroll out suspends");
        host.inViewport=true;
        host.observer.listener.onPreDraw();
        yes(host.manager.starts==2 && host.pending!=null,"visible wakes");
        MaterialMotion.enabled=false;
        host.runFrame();
        yes(host.manager.stops==2 && host.pending==null && motion.time()==0,"reduce motion");
        MaterialMotion.enabled=true;
        host.observer.listener.onPreDraw();
        yes(host.manager.starts==3,"reenabling motion wakes");
        motion.stop();
        yes(host.manager.stops==3 && host.pending==null && host.observer.listener==null,"detached cleanup");
        host.manager.sensorAvailable=false;
        motion.setEnabled(true);
        yes(host.manager.starts==3 && host.pending!=null,"no-sensor ambient fallback");
        motion.stop();
        int starts=host.manager.starts;
        host.manager.sensorAvailable=true;
        motion.setEnabled(true,false);
        yes(host.manager.starts==starts && host.pending!=null,"ornament-only motion needs no sensor");
        motion.stop();
        host.attached=false;
        motion.setEnabled(true);
        yes(host.pending==null && host.observer.listener==null,"detached cannot register");
    }
}
class Color { static final int WHITE=0xffffffff; }
class Rect {}
class Shader { enum TileMode { CLAMP } }
class Matrix {
    float sx,sy,x,y;
    void setScale(float sx,float sy){this.sx=sx;this.sy=sy;x=y=0;}
    void postTranslate(float x,float y){this.x=x;this.y=y;}
}
class RadialGradient extends Shader {
    int color; Matrix matrix;
    RadialGradient(float x,float y,float r,int[] colors,float[] p,TileMode tile){color=colors[0];}
    void setLocalMatrix(Matrix value){matrix=value;}
}
class Paint {
    static final int ANTI_ALIAS_FLAG=1;
    enum Style {FILL}
    int color,alpha; Shader shader;
    Paint(int flags){}
    void setStyle(Style style){}
    void setShader(Shader s){shader=s;}
    void setColor(int c){color=c;alpha=255;}
    void setAlpha(int a){alpha=a;}
}
class Path {
    StringBuilder ops=new StringBuilder();
    void rewind(){ops.setLength(0);}
    void moveTo(float x,float y){lineTo(x,y);}
    void lineTo(float... coords){for(float f:coords) ops.append(f).append(',');}
    void cubicTo(float... coords){lineTo(coords);}
    void close(){}
}
class Canvas {
    StringBuilder ops=new StringBuilder(); int depth,draws;
    void save(){depth++;} void restore(){depth--;}
    void clipRect(float... coords){}
    void log(Paint p,float... a){
        draws++;ops.append(p.color).append(':').append(p.alpha).append(':');
        if(p.shader instanceof RadialGradient r){ops.append(r.color).append(':').append(r.matrix.sx).append(':').append(r.matrix.x);}
        for(float f:a)ops.append(f).append(',');
    }
    void drawRect(float l,float t,float r,float b,Paint p){log(p,l,t,r,b);}
    void drawCircle(float x,float y,float r,Paint p){log(p,x,y,r);}
    void drawPath(Path path,Paint p){log(p);ops.append(path.ops);}
}
class AvatarPalette { static int contrastSurface(int a,int b){return a;} }
class ExpressiveStyle { static int mix(int a,int b,float f){return b ^ (a&0xff);} }
class MaterialMotion { static boolean enabled=true; static boolean expressive(){return enabled;} }
class Surface { static final int ROTATION_0=0, ROTATION_90=1, ROTATION_180=2, ROTATION_270=3; }
class SystemClock { static long now=2000; static long uptimeMillis(){return now;} }
class Sensor { static final int TYPE_GRAVITY=1, TYPE_ACCELEROMETER=2; }
class SensorEvent { float[] values; SensorEvent(float x,float y){values=new float[]{x,y,0};} }
interface SensorEventListener { void onSensorChanged(SensorEvent event); void onAccuracyChanged(Sensor sensor,int accuracy); }
class SensorManager {
    static final int SENSOR_DELAY_UI=1;
    boolean sensorAvailable=true; int starts,stops;
    Sensor getDefaultSensor(int kind){return sensorAvailable?new Sensor():null;}
    boolean registerListener(SensorEventListener listener,Sensor s,int delay){starts++;return true;}
    void unregisterListener(SensorEventListener listener){stops++;}
}
class Context {
    static final String SENSOR_SERVICE="sensor"; SensorManager manager;
    Context(SensorManager manager){this.manager=manager;}
    Object getSystemService(String service){return manager;}
}
class ViewTreeObserver {
    interface OnPreDrawListener { boolean onPreDraw(); }
    OnPreDrawListener listener;
    void addOnPreDrawListener(OnPreDrawListener l){listener=l;}
    void removeOnPreDrawListener(OnPreDrawListener l){if(listener==l)listener=null;}
    boolean isAlive(){return true;}
}
class Display { int getRotation(){return 0;} }
class View {
    static final int VISIBLE=0;
    boolean inViewport=true,attached=true;
    SensorManager manager=new SensorManager(); Context context=new Context(manager);
    ViewTreeObserver observer=new ViewTreeObserver(); Runnable pending;
    boolean isAttachedToWindow(){return attached;} boolean isShown(){return true;}
    boolean hasWindowFocus(){return true;} int getWindowVisibility(){return VISIBLE;} float getAlpha(){return 1;}
    boolean getGlobalVisibleRect(Rect r){return inViewport;}
    ViewTreeObserver getViewTreeObserver(){return observer;}
    Context getContext(){return context;} Display getDisplay(){return new Display();}
    void invalidate(){}
    void postOnAnimationDelayed(Runnable r,long delay){pending=r;}
    void removeCallbacks(Runnable r){if(pending==r)pending=null;}
    void runFrame(){Runnable r=pending;pending=null;r.run();}
}
''' + renderer + style)
    subprocess.run([shutil.which("java"), str(probe)], check=True, timeout=30)
