"""Opt-in recorder UI keeps native commands, gestures and stable camera/layout bounds."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
C = ROOT / "org/telegram/ui/Components"
BASE = (C / "InstantCameraViewBase.java").read_text()
HOST = (C / "ChatActivityEnterView.java").read_text()
PANEL = (C / "RoundRecorderPanel.java").read_text()


def test_explicit_opt_in_and_native_ui_fallback():
    flags = (ROOT / "app/exteraless/features/BuiltInFeatures.java").read_text()
    settings = (ROOT / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    assert "bool(ROUND_RECORDER_PANEL, false)" in java_block(flags, "public static boolean roundRecorderPanel()")
    assert 'toggle("roundRecorderPanel"' in settings
    assert "BuiltInFeatures::roundRecorderPanel" in settings
    snap = java_block(BASE, "protected final void snapshotRecorderPanel()")
    assert "BuiltInFeatures.roundRecorderPanel()" in snap
    for filename in ("InstantCameraView.java", "InstantCameraView2.java"):
        source = (C / filename).read_text()
        show = java_block(source, "public void showCamera(boolean fromPaused)")
        start = java_block(show, "if (!fromPaused)")
        assert "snapshotRecorderPanel();" in start
        assert "configureRecorderMuteBadge(muteImageView);" in start
        assert show.count("snapshotRecorderPanel();") == 1
        assert "configureRecorderPanelControls(buttonsLayout, switchCameraButton, flashButton" in source
        assert "recorderPanelPreviewSize(" in source
    sync = java_block(BASE, "private boolean syncRecorderPanel()")
    assert sync.index("if (!recorderPanelActive)") < sync.index("new RoundRecorderPanel")
    assert "recorderPanelSession && visible && fits && !recorderCameraClosing" in sync
    assert "recorderHost.canDisplayRoundRecorderPanel()" in sync
    fits=java_block(BASE,"private boolean recorderPanelFits()")
    assert "dp(320)" in fits and "dp(510)" in fits
    eligibility = java_block(HOST, "public boolean canDisplayRoundRecorderPanel()")
    assert "recordingAudioVideo && isInVideoMode()" in eligibility
    assert "!isStories" in eligibility and "!dictHold()" in eligibility
    assert "recordedAudioPanel.getVisibility() != VISIBLE" in eligibility


def test_recording_uses_same_actual_actions_and_preserves_input_gesture():
    assert "recordCircle.setLockTranslation(y) == 2" in HOST
    assert "startLockTransition()" in HOST
    send = java_block(HOST, "private void sendLockedVideoRecording()")
    assert "AlertsCreator.ensurePaidMessageConfirmation" in send
    assert "NekoConfig.confirmAVMessage.Bool() ? 3 : 1" in send
    assert "delegate.needStartRecordVideo" in send
    assert "voiceOnce ? 0x7FFFFFFF : 0" in send
    assert HOST.count("sendLockedVideoRecording();") == 2
    panel_send = java_block(HOST, "public void sendRoundRecorderPanel()")
    assert "if (!canSendRoundRecorderPanel()) return;" in panel_send
    assert "slideText.setEnabled(false)" in panel_send
    assert "slideText.isEnabled()" in java_block(HOST, "public boolean canSendRoundRecorderPanel()")
    assert "slideText.onCancelButtonPressed()" in java_block(HOST, "public void cancelRoundRecorderPanel()")
    assert "delegate.toggleVideoRecordingPause()" in java_block(HOST, "public void pauseRoundRecorderPanel()")
    assert "toggleDraftVoiceOnce" in java_block(HOST, "public void toggleRoundRecorderOnce()")
    for action in ("cancelRoundRecorderPanel", "pauseRoundRecorderPanel", "sendRoundRecorderPanel"):
        assert "host."+action+"()" in PANEL
    assert "setClickable(true)" in PANEL
    # Native timer drawing (typing/limit checks) is retained underneath the new surface.
    chat = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
    assert "if (showRound && !instantCameraView.isRecorderPanelActive())" in chat
    assert "if (showRound && instantCameraView.isRecorderPanelActive())" in chat
    assert "chatActivityEnterView.isRecordCircleOrControlsView(child)" in chat


def test_same_native_camera_controls_are_restored_and_fade_is_lifecycle_safe():
    bind = java_block(PANEL, "void bind(")
    assert "controls.removeView(camera)" in bind
    assert "cameraRow.addView(camera" in bind
    assert "oldZoomParent.removeView(zoom)" in bind
    assert "zoom.setEmbeddedRecorderPanel(true)" in bind
    unbind = java_block(PANEL, "void unbind()")
    assert "oldButtons.addView(switchCamera, 0, switchParams)" in unbind
    assert "oldButtons.addView(flash, 1, flashParams)" in unbind
    assert "oldZoomParent.addView(zoom" in unbind
    assert "zoom.setEmbeddedRecorderPanel(false)" in unbind
    assert "setClipChildren(recorderOldClipChildren)" in BASE
    sync = java_block(BASE, "private boolean syncRecorderPanel()")
    assert "recorderPanelExit != exit || recorderCameraClosing" in sync
    assert "MaterialMotion.enabled()" in sync and "MaterialMotion.duration(recorderIosStyle ? 180 : 160)" in sync
    assert "finishRecorderPanelPresentation()" in java_block(BASE, "protected void onDetachedFromWindow()")
    assert "cancelRecorderPanelExit()" in java_block(BASE, "private void finishRecorderPanelPresentation()")
    # Retain exactly one anchored send slot through the full native lock morph.
    update = java_block(PANEL, "void update(float alpha)")
    assert "host.roundRecorderLockProgress()" in update
    assert "cameraGlyph.setAlpha(1f-t)" in update and "sendGlyph.setAlpha(t)" in update
    assert "setLayoutParams" not in update and "send.setTranslation" not in update
    assert "send.setEnabled(locked && host.canSendRoundRecorderPanel())" in update
    assert "MaterialMotion.enabled()" in update
    assert "host.roundRecorderTimerText(ms)" in update
    assert "session.setZoom(zoomProgress)" in java_block((C / "InstantCameraView2.java").read_text(), "private void setRecorderPanelZoom(")


def test_preview_geometry_and_lock_morph_probe(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    geometry = java_block(BASE, "private static int zentibaBottomReserve(") + java_block(BASE, "protected final int recorderPanelPreviewSize(") + java_block(BASE, "protected final float recorderPanelPreviewOffset(")
    geometry = geometry.replace("org.telegram.messenger.AndroidUtilities.", "AndroidUtilities.").replace("app.exteraless.camera.RoundRecorderStyle.IOS_PREVIEW_MAX_DP", "369")
    lock = java_block(HOST, "public float roundRecorderLockProgress()")
    src = tmp_path / "RecorderPanelProbe.java"
    src.write_text("""
class RecorderPanelProbe {
    static float density=1;
    static class AndroidUtilities { static int dp(float v) { return (int)Math.ceil(v*density); } static float dpf2(float v){return v*density;} }
    static class RoundRecorderPanel { static final int HEIGHT=140; }
    int recorderBottomInset, width, height, padding;
    boolean bound, locked, recorderIosStyle, recorderIosPanelPresented;
    float snapAnimationProgress;
    class SlideText { float cancelToProgress; }
    SlideText slideText=new SlideText();
    boolean isRecordLocked(){return locked;}
    boolean hasRecorderPanelControls(){return bound;}
    int getMeasuredHeight(){return height;}
    int getMeasuredWidth(){return width;}
    int getPaddingBottom(){return padding;}
""" + geometry + lock + """
    public static void main(String[] args) {
        RecorderPanelProbe p=new RecorderPanelProbe();
        for(float d:new float[]{1,1.5f,2,2.625f,3,3.5f,4}) {
            density=d;
            for(int w=320;w<=900;w+=11) for(int h=510;h<=1100;h+=17) {
                for(int inset:new int[]{0,16,24,48}) {
                    p.width=AndroidUtilities.dp(w); p.height=AndroidUtilities.dp(h+inset);
                    p.recorderBottomInset=AndroidUtilities.dp(inset);
                    p.padding=AndroidUtilities.dp(inset+64);
                    p.bound=false;
                    int nativeSize=AndroidUtilities.dp(w);
                    if(p.recorderPanelPreviewSize(nativeSize,p.width,p.height)!=nativeSize || p.recorderPanelPreviewOffset(nativeSize)!=0) throw new Error("old layout changed");
                    p.bound=true;
                    for(boolean ios:new boolean[]{false,true}){
                        p.recorderIosStyle=ios;
                        int size=p.recorderPanelPreviewSize(nativeSize,p.width,p.height);
                        for(int extra:new int[]{0,AndroidUtilities.dp(28)}) {
                            float cameraSize=size+extra;
                            float cy=(p.height-p.padding)/2f+p.recorderPanelPreviewOffset((int)cameraSize);
                            float bottom=cy+cameraSize/2f;
                            float panelTop=p.height-p.recorderBottomInset-AndroidUtilities.dp(140);
                            if(ios) panelTop=p.height-p.recorderBottomInset-zentibaBottomReserve(p.width)+AndroidUtilities.dp(14);
                            if(cameraSize>p.width+1 || bottom>panelTop-AndroidUtilities.dp(14)+1 || cy-cameraSize/2f<0) throw new Error("overlap "+ios+" "+w+" "+h+" "+inset+" "+extra);
                        }
                    }
                }
            }
        }
        p.locked=false;p.snapAnimationProgress=.5f;p.slideText.cancelToProgress=.7f;
        if(p.roundRecorderLockProgress()!=0) throw new Error("unlock");
        p.locked=true;
        float prev=0;
        for(int i=0;i<=1000;i++){
            p.snapAnimationProgress=(i/1000f)*(i/1000f);p.slideText.cancelToProgress=i/1000f;
            float k=p.roundRecorderLockProgress();
            if(k<prev||k<0||k>1)throw new Error("nonmonotone");
            prev=k;
        }
        if(prev!=1)throw new Error("did not finish");
    }
}
""")
    subprocess.run([javac, "-d", str(tmp_path), str(src)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "RecorderPanelProbe"], check=True, timeout=30)

def test_visual_ownership_outlasts_native_stop_and_pause():
    sync = java_block(BASE, "private boolean syncRecorderPanel()")
    assert sync.index("recorderPanel.freezeInteractions()") < sync.index("if (recorderCameraClosing)")
    assert "recorderPanel.setAlpha(recorderCameraButtons.getAlpha())" in sync
    assert "recorderHost.isRoundRecorderPreviewReady()" in sync
    assert "recorderPanelWaitingSince" in sync
    assert sync.count("recorderPanelActive = false") == 0
    assert "recorderCameraClosing = !open" in java_block(BASE, "protected final void dispatchAnimationState(")
    assert "recorderPanelActive = false" in java_block(BASE, "private void finishRecorderPanelPresentation()")
    ready = java_block(HOST, "public boolean isRoundRecorderPreviewReady()")
    assert "videoToSendMessageObject != null" in ready and "videoTimelineView.getAlpha() >= .995f" in ready
    assert "runningAnimationAudio == null || !runningAnimationAudio.isRunning()" in ready

def test_root_routes_only_new_touches_to_visual_recorder():
    chat = (ROOT / "org/telegram/ui/ChatActivity.java").read_text()
    region = chat[chat.index("private InstantCameraViewBase recorderGestureTarget;"):]
    dispatch = java_block(region, "public boolean dispatchTouchEvent(MotionEvent ev)")
    assert dispatch.index("instantCameraView.dispatchRecorderPanelTouch(ev, true)") < dispatch.index("QuickStickers.onChatTouchEvent")
    assert "recorderAction == MotionEvent.ACTION_DOWN" in dispatch
    assert "else if (recorderGestureTarget != null)" in dispatch
    assert "target.dispatchRecorderPanelTouch(ev, false)" in dispatch
    assert "recorderAction == MotionEvent.ACTION_UP || recorderAction == MotionEvent.ACTION_CANCEL" in dispatch
    assert "dp(HEIGHT + OVERHANG) + inset" in java_block(PANEL, "void updateInsets(")
    assert "OVERHANG + 72" in PANEL and "OVERHANG + 12" in PANEL

def test_touch_geometry_and_capture_probe(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    route = java_block(BASE,"public final boolean dispatchRecorderPanelTouch(")
    cancel = java_block(BASE,"private void cancelRecorderPanelTouch()").replace("android.os.SystemClock.uptimeMillis()", "0L")
    accepts = java_block(BASE,"private boolean recorderPanelAcceptsTouch()")
    zoom_route = java_block(BASE,"private boolean dispatchZentibaZoomTouch(")
    zoom_cancel = java_block(BASE,"private void cancelZentibaZoomTouch()").replace("android.os.SystemClock.uptimeMillis()", "0L")
    hit = java_block(PANEL,"boolean hitRecorderControl(") + java_block(PANEL,"private static boolean hitVisibleControl(")
    src = tmp_path / "RecorderTouchProbe.java"
    src.write_text("""
class RecorderTouchProbe {
    static final int VISIBLE=0;
    static int dp(int v){return v;}
    static class MotionEvent {
        static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3;
        float x,y; int a;
        MotionEvent(int a,float x,float y){this.a=a;this.x=x;this.y=y;}
        static MotionEvent obtain(MotionEvent e){return new MotionEvent(e.a,e.x,e.y);}
        static MotionEvent obtain(long a,long b,int c,float x,float y,int d){return new MotionEvent(c,x,y);}
        int getActionMasked(){return a;}
        float getX(){return x;} float getY(){return y;}
        void offsetLocation(float x,float y){this.x+=x;this.y+=y;}
        void recycle(){}
    }
    static class View {
        float x,y,alpha=1;
        int w,h,vis=VISIBLE;
        View(float x,float y,int w,int h){this.x=x;this.y=y;this.w=w;this.h=h;}
        View parent;
        View getParent(){return parent;}
        float getX(){return x;} float getY(){return y;} float getAlpha(){return alpha;}
        int getWidth(){return w;} int getHeight(){return h;} int getVisibility(){return vis;}
    }
    static class Panel extends View {
        static final int OVERHANG=76;
        boolean bound=true, iosStyle;
        static class Zentiba { boolean hit(float x,float y){return x==1&&y==2;} }
        Zentiba zentiba;
        View cameraRow=new View(16,88,96,44), actions=new View(0,0,220,56), pause=new View(264,88,40,40);
        View onceGlyph=new View(16,28,40,40), lockHint=new View(264,5,40,58), shape=new View(64,24,48,48);
        int downs,ups,cancels,moves;
        Panel(){super(0,480,320,216); actions.parent=new View(16,148,288,56);}
        boolean dispatchTouchEvent(MotionEvent ev){
            switch(ev.a){case 0:downs++;break;case 1:ups++;break;case 2:moves++;break;case 3:cancels++;break;}
            return true;
        }
""" + hit + """
    }
    static class Host { boolean enabled=true; boolean canDisplayRoundRecorderPanel(){return enabled;} }
    static class Zoom extends View {
        int downs,ups,cancels,moves;
        Zoom(){super(50,340,190,64);}
        boolean containsTouch(float x,float y){return x>=0&&x<w&&y>=0&&y<h;}
        boolean dispatchTouchEvent(MotionEvent ev){
            switch(ev.a){case 0:downs++;break;case 1:ups++;break;case 2:moves++;break;case 3:cancels++;break;}
            return true;
        }
    }
    boolean recorderIosStyle,zentibaZoomTouchActive;
    Zoom zentibaZoomDial=new Zoom();
    Host recorderHost=new Host(); Panel recorderPanel=new Panel();
    boolean recorderPanelActive=true, recorderPanelTouchActive, recorderCameraClosing;
    Object recorderPanelExit;
    int getVisibility(){return VISIBLE;}
    float getX(){return 4;} float getY(){return 6;}
""" + route + cancel + accepts + zoom_route + zoom_cancel + """
    boolean event(int a,int x,int y,boolean fresh){return dispatchRecorderPanelTouch(new MotionEvent(a,x+4,y+486),fresh);}
    static void require(boolean v){if(!v)throw new Error("touch routing");}
    public static void main(String[] args){
        RecorderTouchProbe r=new RecorderTouchProbe(); Panel p=r.recorderPanel;
        require(!r.event(0,150,20,true)); // blank transparent overhang
        require(r.event(0,85,40,true)); // shape control actually captures a full tap
        require(r.event(1,85,40,false)); require(p.downs==1&&p.ups==1);
        p.downs=p.ups=0;
        p.shape.vis=8; require(!r.event(0,85,40,true)); p.shape.vis=VISIBLE;
        require(r.event(0,25,40,true)); // view once, above original panel
        require(r.event(1,25,40,false)); require(p.downs==1&&p.ups==1);
        require(r.event(0,280,20,true)); // lock, above original panel
        require(r.event(2,280,110,false)); require(p.moves==1);
        r.recorderHost.enabled=false;
        require(r.event(1,280,110,false)); require(p.cancels==1&&p.ups==1);
        require(r.event(0,150,120,true)); require(r.event(1,150,120,false)); // outgoing blocked
        require(p.downs==2&&p.ups==1);
        r.recorderHost.enabled=true;
        for(int i=0;i<1000;i++){
            require(r.event(0,150,120,true)); require(r.event(1,150,120,false));
        }
        require(p.downs==1002&&p.ups==1001&&p.cancels==1);
        r.recorderIosStyle=true;
        require(r.dispatchRecorderPanelTouch(new MotionEvent(0,100,360),true));
        require(r.dispatchRecorderPanelTouch(new MotionEvent(2,170,361),false));
        require(r.dispatchRecorderPanelTouch(new MotionEvent(1,170,361),false));
        require(r.zentibaZoomDial.downs==1&&r.zentibaZoomDial.moves==1&&r.zentibaZoomDial.ups==1);
        require(!r.dispatchRecorderPanelTouch(new MotionEvent(0,249,360),true)); // outside zoom and panel
        require(r.dispatchRecorderPanelTouch(new MotionEvent(0,100,360),true));
        r.recorderHost.enabled=false;
        require(r.dispatchRecorderPanelTouch(new MotionEvent(1,100,360),false));
        require(r.zentibaZoomDial.cancels==1&&r.zentibaZoomDial.ups==1);
        r.recorderHost.enabled=true;
        r.recorderCameraClosing=true;
        require(r.event(0,150,120,true)); require(r.event(1,150,120,false));
        require(p.downs==1002&&p.ups==1001); // no phantom send
    }
}
""")
    subprocess.run([javac,"-d",str(tmp_path),str(src)],check=True,timeout=30)
    subprocess.run([java,"-cp",str(tmp_path),"RecorderTouchProbe"],check=True,timeout=30)
