"""Probe the prototype's native Android geometry and the real recorder routes."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
J = ROOT / "TMessagesProj/src/main/java"
C = J / "org/telegram/ui/Components"
GEOMETRY = J / "app/exteraless/camera/ZentibaRoundGeometry.java"

def test_geometry_spring_continuity_fit_and_pour(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java: pytest.skip("JDK required")
    probe = tmp_path / "ZentibaProbe.java"
    probe.write_text("""
import app.exteraless.camera.ZentibaRoundGeometry;
class ZentibaProbe {
    static void yes(boolean v){if(!v)throw new AssertionError();}
    static void near(double a,double b,double e){if(Math.abs(a-b)>e)throw new AssertionError(a+" != "+b);}
    static void fit(double[] s){for(int i=0;i<180;i++){double r=ZentibaRoundGeometry.fit(s)*ZentibaRoundGeometry.edgeAtIndex(s,i);yes(r>0&&r<=1.00001);}}
    public static void main(String[] args){
        for(int i=0;i<4;i++){double[] s=ZentibaRoundGeometry.coefficients(i);fit(s);yes(ZentibaRoundGeometry.contains(s,50,50,100,100));yes(!ZentibaRoundGeometry.contains(s,0,0,100,100));}
        var m=new ZentibaRoundGeometry.ShapeMotion();m.reset(0,0);m.to(1,.1);
        double t=.175;double[] a=m.at(t),before=m.at(t-.0001);m.to(3,t);double[] b=m.at(t),after=m.at(t+.0001);
        for(int i=0;i<14;i++){near(a[i],b[i],.000001);near((a[i]-before[i])/.0001,(after[i]-b[i])/.0001,.02);}
        for(int i=0;i<500;i++)fit(m.at(t+i*.002));
        near(ZentibaRoundGeometry.rowCollapse(0,.02,true),0,1e-8);
        yes(ZentibaRoundGeometry.rowCollapse(3,.05,true)>0);
        near(ZentibaRoundGeometry.rowCollapse(0,.02,false),1,1e-8);
        yes(ZentibaRoundGeometry.rowCollapse(0,.05,true)>0);
        yes(ZentibaRoundGeometry.drop(.04,true)>0);
        near(ZentibaRoundGeometry.drop(0,true),0,1e-8);
        // Ref: the rail's right edge and pause stay anchored, the other
        // centers remain spaced equally while shifting left across all frames.
        for(boolean hasOnce:new boolean[]{false,true}){
          near(ZentibaRoundGeometry.controlCenter(0,0,hasOnce),61.3,.001);
          near(ZentibaRoundGeometry.controlCenter(1,0,hasOnce),141.3,.001);
          near(ZentibaRoundGeometry.controlCenter(3,0,hasOnce),301,.001);
          double prev=61.3;
          for(int i=0;i<=100;i++){
            float f=i/100f,room=ZentibaRoundGeometry.selectorRoom(f);
            double flash=ZentibaRoundGeometry.controlCenter(0,f,hasOnce),flip=ZentibaRoundGeometry.controlCenter(1,f,hasOnce);
            double c=ZentibaRoundGeometry.controlCenter(2,f,hasOnce),d=ZentibaRoundGeometry.controlCenter(3,f,hasOnce);
            near(flip-flash,80,.001);yes(flash<=prev+.001);prev=flash;
            near(d+(62+room)/2,332,.001);
            yes(d-(62+room)/2-(hasOnce?c:flip)>=31+17.9);
          }
          near(ZentibaRoundGeometry.controlCenter(0,1,hasOnce),hasOnce?-80:-.3,.001);
          near(ZentibaRoundGeometry.controlCenter(1,1,hasOnce),hasOnce?0:79.7,.001);
          near(ZentibaRoundGeometry.controlCenter(3,1,hasOnce),230.35,.001);
        }
        near(ZentibaRoundGeometry.PAUSE_CENTER,381,.001);
        near(ZentibaRoundGeometry.CONTROL_ROW_BOTTOM,151,.001);
        near(ZentibaRoundGeometry.pourProgress(0,0,false),0,1e-8);
        yes(ZentibaRoundGeometry.pourProgress(.05,0,false)>ZentibaRoundGeometry.pourProgress(.05,1,false));
        near(ZentibaRoundGeometry.pourProgress(.3,1,true),0,1e-8);
        float[] p=new float[2];ZentibaRoundGeometry.pourPoint(p,0,200,100,220,200,100,400,700,0,false);
        near(p[0],400,1e-4);near(p[1],700,1e-4);
        ZentibaRoundGeometry.pourPoint(p,0,200,100,220,200,100,400,700,.62,false);
        near(p[0],200,.005);near(p[1],100,.005);
        ZentibaRoundGeometry.pourPoint(p,0,200,100,220,200,100,400,700,.3,true);
        near(p[0],400,1e-4);near(p[1],700,1e-4);
    }
}
""")
    subprocess.run([javac,"-d",str(tmp_path),str(GEOMETRY),str(probe)],check=True)
    subprocess.run([java,"-cp",str(tmp_path),"ZentibaProbe"],check=True)

def test_actual_camera_and_user_entry_shape_is_session_local():
    base=(C/"InstantCameraViewBase.java").read_text()
    panel=(C/"RoundRecorderPanel.java").read_text()
    controls=(C/"ZentibaRoundControls.java").read_text()
    settings=(J/"app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    assert 'link("roundRecorderStyle"' in settings
    assert "recorderPanel.configureZentiba(zentibaVisual, this::chooseZentibaShape" in base
    assert "recorderIosStyle ? zentibaVisual.selected()" in base
    method=java_block(base,"protected final void chooseZentibaShape(")
    assert "LocalRoundVideoShape.select(" not in method
    assert "zentibaChosenShape = shape" in method
    assert "zentiba.hit(x, y)" in panel and "zentiba.update()" in panel
    assert "shapeAction.accept(over)" in controls and "ZentibaRoundGeometry.selector(" in controls
    assert "ZentibaRoundGeometry.rowCollapse(" in controls and "host.pauseRoundRecorderPanel()" in controls
    assert "host::sendRoundRecorderPanel" in controls
    for filename in ("InstantCameraView.java","InstantCameraView2.java"):
        source=(C/filename).read_text()
        assert "clipZentiba(canvas, 0, 0, getWidth(), getHeight())" in source
        assert "prepareZentibaPour(" not in source
        assert "zentibaOriginTranslationX()" in source and "zentibaOriginTranslationY()" in source
        animation=java_block(source,"public void startAnimation(boolean open, boolean fromPaused)")
        assert "final float currentY = animationTranslationY" in animation
        assert "final float currentX = cameraContainer.getTranslationX()" in animation
        assert "if (firstOpen)" in animation and "!reversing" in animation
        assert "startY +" in animation
        assert "ZentibaRoundGeometry.contains(" in source
        assert "updateZentibaZoom(" in source
    assert "getBitmap(" not in base and "zentibaVisual.pour(" not in base
    assert "roundRecorderOriginOnScreen(zentibaOrigin)" in base
    assert "usesZentibaSendTransition()" in (C.parent/"ChatActivity.java").read_text()

def test_zoom_is_real_and_no_fake_camera():
    dial=(C/"ZentibaZoomDial.java").read_text()
    assert "action.accept(ratio)" in dial
    assert "Math.max(min,Math.min(max,value))" in dial
    assert "heldRatio*Math.pow(2" in dial
    v2=(C/"InstantCameraView2.java").read_text()
    assert "updateZentibaZoom(1f, stateInfo != null && stateInfo.canControlCamera()" in v2
    legacy=(C/"InstantCameraView.java").read_text()
    assert "applyZoomStep((float)value, true)" in legacy


def test_cancelled_or_delivered_session_cannot_start_reverse_transition():
    v2=(C/"InstantCameraView2.java").read_text()
    cancel=java_block(v2,"public void cancel(boolean byGesture)")
    assert cancel.index("State.RELEASED || state == RoundVideoSession.State.COMPLETED") < cancel.index("startAnimation(false, false)")
    assert cancel.index("isSendFinishing()") < cancel.index("startAnimation(false, false)")

def test_live_native_ownership_and_touchable_controls():
    base=(C/"InstantCameraViewBase.java").read_text()
    controls=(C/"ZentibaRoundControls.java").read_text()
    panel=(C/"RoundRecorderPanel.java").read_text()
    host=(C/"ChatActivityEnterView.java").read_text()
    bind=java_block(panel,"void bind(")
    assert "cameraRow.removeView(camera)" in bind and "oldButtons.setVisibility(INVISIBLE)" in bind
    assert "addView(flash, 1)" in controls and "addView(flip, 2)" in controls
    assert "nativeFlash.performClick()" not in controls and "nativeFlip.performClick()" not in controls
    assert "v.setVisibility(visible?VISIBLE:INVISIBLE)" in controls
    layout=java_block(controls,"private void layoutAt(long now)")
    assert "ZentibaRoundGeometry.controlCenter(i,open,hasOnce)" in layout
    assert "float alpha=1-q;" in layout
    assert "Math.min(room," not in layout and "1-p*1.6f" not in layout
    assert "getScaledTouchSlop())choosing=true" in controls
    assert "normalized=(x-width/2)/q+width/2" in controls
    assert "oldButtons.setVisibility(oldButtonsVisibility)" in java_block(panel,"void unbind()")
    assert "tickIosRoundRecorderClock()" in controls
    assert "updateRecordingClock(System.currentTimeMillis(), roundRecorderElapsed())" in host
    assert "hidesNativeIosRecordingComposer()" in java_block(host,"public void drawBackground(")
    assert "if (hidesNativeIosRecordingComposer())" in host
    assert "saveLayerAlpha(0, 0, getWidth(), getHeight(), 0)" not in host
    sync=java_block(base,"private boolean syncRecorderPanel()")
    assert "!recorderIosStyle && !recorderHost.isRoundRecorderPreviewReady()" in sync
    assert "resumeZentibaIfFrozen()" in sync
    assert "recorderPanel.getAlpha() == 0f" in sync

def test_pause_reveal_has_single_native_owner():
    base=(C/"InstantCameraViewBase.java").read_text()
    host=(C/"ChatActivityEnterView.java").read_text()
    outer=(C/"chat/ChatInputViewsContainer.java").read_text()
    sync=java_block(base,"private boolean syncRecorderPanel()")
    reveal=java_block(base,"private void startIosPreviewReveal()")
    assert "recorderPanel.setAlpha(0f)" in reveal
    assert reveal.index("recorderPanel.setAlpha(0f)") < reveal.index("setIosRoundPreviewReveal")
    # The outgoing live row must not animate the paused preview at the same time.
    exit_update = java_block(sync,"exit.addUpdateListener(a ->")
    assert "setIosRoundPreviewReveal" not in exit_update
    assert "if (recorderHost.isRoundRecorderPreviewReady()) startIosPreviewReveal()" in sync
    assert "recorderIosStyle && !recorderHost.isRoundRecorderPreviewReady()" in sync
    assert "roundRecorderIosSession || recordedAudioPanel" in java_block(host,"public boolean canDisplayRoundRecorderPanel()")
    assert "isRoundRecorderPreviewReady() ? iosRoundPreviewReveal : 0f" in java_block(host,"public float iosRecorderComposerVisibility()")
    assert "saveLayerAlpha" not in java_block(host,"public void draw(Canvas canvas)")
    assert "saveLayerAlpha" in java_block(outer,"protected void dispatchDraw(@NonNull Canvas canvas)",after="private float iosRecorderComposerVisibility()")
    assert "if (visibility <= 0f) return;" in outer
    assert "canvas.scale" not in java_block(host,"private void drawIosRoundPreviewControls(Canvas canvas)")
    native=java_block(base,"private void updateNativeIosRecorderChrome(boolean suppress)")
    assert "setVisibility(INVISIBLE)" in native and "setVisibility(VISIBLE)" in native
    assert "setEnabled(false)" in native and "setEnabled(true)" in native
    assert "updateNativeIosRecorderChrome(false)" in java_block(base,"protected final void snapshotRecorderPanel()")
    assert "iosRecorderComposerTouchBlocked" in java_block(host,"public boolean dispatchTouchEvent(MotionEvent event)",after="private boolean iosRecorderComposerTouchBlocked")

def test_actual_pause_resume_layout_has_fixed_hit_targets(tmp_path):
    javac,java=shutil.which("javac"),shutil.which("java")
    if not javac or not java: pytest.skip("JDK required")
    layout=java_block((C/"ZentibaRoundControls.java").read_text(),"private void layoutAt(long now)")
    layout=layout.replace("app.exteraless.appearance.MaterialMotion.enabled()", "motion")
    probe=tmp_path/"PauseLayoutProbe.java"
    probe.write_text("""
import app.exteraless.camera.ZentibaRoundGeometry;
class PauseLayoutProbe {
    static boolean motion=true;
    static final int VISIBLE=0,INVISIBLE=4;
    static class View {
        float x,y,w,h,alpha; int visibility; boolean enabled=true;
        boolean isEnabled(){return enabled;} void setAlpha(float a){alpha=a;}
        void setVisibility(int v){visibility=v;}
    }
    static class Rail extends View {boolean choosing;}
    static class Host {boolean canUseRoundRecorderOnce(){return true;}}
    View[] opt={new View(),new View(),new View()};
    View timeBar=new View(),timer=new View(),cancel=new View(),pause=new View(),send=new View();
    Rail shapes=new Rail();Host host=new Host();
    long selectorDeadline,transitionStart,selectionStart;
    boolean expanded,frozen,returning,transitioning;
    float open,startOpen;
    int inset;
    int getWidth(){return 440;} int getHeight(){return 300;} float u(){return 1;}
    void place(View v,float x,float y,float w,float h){v.x=x;v.y=y;v.w=w;v.h=h;}
    void setExpanded(boolean value){expanded=value;}
    void setTranslationY(float value){}
    void postInvalidateOnAnimation(){}
    void postInvalidateDelayed(long value){}
""" + layout + """
    static void yes(boolean v){if(!v)throw new AssertionError();}
    void verifyGeometry(){
        yes(send.w==106&&send.h==106&&pause.w==62&&pause.h==62);
        yes(timeBar.w==381&&timeBar.h==47.4f);
        View[] views={opt[0],opt[1],opt[2],shapes,pause};
        for(int i=1;i<views.length;i++) {
            // Fixed left/right positions do not stack while fading down/up.
            yes(views[i-1].x+views[i-1].w/2<=views[i].x-views[i].w/2+.001);
        }
    }
    public static void main(String[] args) {
        PauseLayoutProbe p=new PauseLayoutProbe();
        for(boolean enabled:new boolean[]{true,false}){
            motion=enabled;
            p.transitionStart=1000;p.transitioning=true;p.frozen=true;p.returning=false;
            for(long t=1000;t<=1900;t+=5){p.layoutAt(t);p.verifyGeometry();}
            yes(p.send.alpha==0&&p.pause.alpha==0);
            p.transitionStart=2000;p.transitioning=true;p.frozen=false;p.returning=true;
            for(long t=2000;t<=2900;t+=5){p.layoutAt(t);p.verifyGeometry();}
            yes(p.send.alpha==1&&p.pause.alpha==1);
        }
    }
}
""")
    subprocess.run([javac,"-d",str(tmp_path),str(GEOMETRY),str(probe)],check=True)
    subprocess.run([java,"-cp",str(tmp_path),"PauseLayoutProbe"],check=True)

def test_real_ownership_gates_pause_resume_and_compact_fallback(tmp_path):
    javac,java=shutil.which("javac"),shutil.which("java")
    if not javac or not java: pytest.skip("JDK required")
    host=(C/"ChatActivityEnterView.java").read_text()
    base=(C/"InstantCameraViewBase.java").read_text()
    gates=java_block(host,"public float iosRecorderComposerVisibility()")+java_block(host,"public boolean canDisplayRoundRecorderPanel()")
    native=java_block(base,"private void updateNativeIosRecorderChrome(boolean suppress)")
    probe=tmp_path/"PauseOwnershipProbe.java"
    probe.write_text("""
class PauseOwnershipProbe {
    static final int VISIBLE=0,INVISIBLE=4,GONE=8;
    static class View {
        int visibility=VISIBLE;boolean enabled=true;
        int getVisibility(){return visibility;}
        void setVisibility(int v){visibility=v;}
        void setEnabled(boolean v){enabled=v;}
    }
    boolean roundRecorderIosSession,roundRecorderPanelActive,previewReady;
    boolean destroyed,isStories,recordingAudioVideo,videoMode=true,dict;
    float iosRoundPreviewReveal;
    boolean isRoundRecorderPreviewReady(){return previewReady;}
    boolean isInVideoMode(){return videoMode;}
    boolean dictHold(){return dict;}
    View recordCircle=new View(),recordPanel=new View(),recordedAudioPanel=new View();
    View recorderCameraButtons=new View(),recorderZoom=new View();
    boolean recorderNativeChromeSuppressed,bound;
    boolean hasRecorderPanelControls(){return bound;}
""" + gates + native + """
    static void yes(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args) {
        PauseOwnershipProbe p=new PauseOwnershipProbe();
        p.roundRecorderIosSession=true;p.roundRecorderPanelActive=true;p.recordingAudioVideo=true;
        // The native timeline remains VISIBLE on resume; custom ownership starts anyway.
        yes(p.canDisplayRoundRecorderPanel());yes(p.iosRecorderComposerVisibility()==0f);
        p.recordingAudioVideo=false;p.previewReady=false;p.iosRoundPreviewReveal=0f;
        yes(!p.canDisplayRoundRecorderPanel());yes(p.iosRecorderComposerVisibility()==0f);
        // Even a stale animation update cannot reveal a preview that is not actually ready.
        p.iosRoundPreviewReveal=.75f;yes(p.iosRecorderComposerVisibility()==0f);
        p.previewReady=true;yes(p.iosRecorderComposerVisibility()==.75f);
        p.roundRecorderPanelActive=false;yes(p.iosRecorderComposerVisibility()==1f);
        p.updateNativeIosRecorderChrome(true);
        yes(p.recorderCameraButtons.visibility==INVISIBLE&&!p.recorderZoom.enabled);
        // While real controls are attached to the custom panel, do not disable them.
        p.bound=true;p.recorderCameraButtons.visibility=VISIBLE;p.recorderZoom.enabled=true;
        p.updateNativeIosRecorderChrome(true);
        yes(p.recorderCameraButtons.visibility==VISIBLE&&p.recorderZoom.enabled);
        // Losing compact geometry, cancelling or starting another style restores native controls.
        p.bound=false;p.updateNativeIosRecorderChrome(false);
        yes(p.recorderCameraButtons.visibility==VISIBLE&&p.recorderZoom.enabled&&!p.recorderNativeChromeSuppressed);
        p.roundRecorderIosSession=false;p.recordingAudioVideo=true;
        yes(!p.canDisplayRoundRecorderPanel());yes(p.iosRecorderComposerVisibility()==1f);
        p.recordedAudioPanel.visibility=GONE;
        yes(p.canDisplayRoundRecorderPanel());
    }
}
""")
    subprocess.run([javac,"-d",str(tmp_path),str(probe)],check=True)
    subprocess.run([java,"-cp",str(tmp_path),"PauseOwnershipProbe"],check=True)
