"""Actual row spring / gesture release and transport ownership regression probes."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

J=Path(__file__).resolve().parents[1]/"TMessagesProj/src/main/java"
C=J/"app/exteraless/player"

@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"),reason="requires JDK")
def test_interrupted_transport_press_returns_to_rest(tmp_path):
    row=(C/"ControlsRow.java").read_text()
    morph=(C/"MorphButton.java").read_text()
    row_methods="\n".join(java_block(row,sig) for sig in (
        "public void onPressChanged(", "private void updateTargets(", "private void updateVoiceTargets(",
        "private void setWidth(", "protected void onDetachedFromWindow("
    )).replace("app.exteraless.appearance.MaterialMotion.enabled()","motion")
    morph_methods="\n".join(java_block(morph,sig) for sig in (
        "public void setPressed(", "public void setEnabled(", "protected void onDetachedFromWindow("
    ))
    spring=(C/"Spring.java").read_text().replace("package app.exteraless.player;","")
    (tmp_path/"Spring.java").write_text(spring)
    (tmp_path/"PressLifecycleProbe.java").write_text("""
class View {
    boolean pressed,enabled=true;
    int visibility=0;
    void setPressed(boolean p){pressed=p;}
    boolean isPressed(){return pressed;}
    void setEnabled(boolean e){enabled=e;}
    boolean isEnabled(){return enabled;}
    int getVisibility(){return visibility;}
    protected void onDetachedFromWindow(){}
}
public class PressLifecycleProbe extends View {
    static final int VISIBLE=0;
    boolean playing,shuffleOn,repeatOn,voiceMode,motion=true,ticking;
    long lastFrame;
    Runnable tick=()->{};
    int removed;
    boolean isAttachedToWindow(){return true;}
    static int dp(float v){return Math.round(v);}
    int getWidth(){return 0;}
    int getHeight(){return 0;}
    void measureButtons(){}
    void layoutButtons(int w,int h){}
    void startTick(){ticking=true;}
    void removeCallbacks(Runnable callback){if(callback==tick)removed++;}
    interface PressListener { void onPressChanged(MorphButton button,boolean pressed); }
    class MorphButton extends View {
        Spring width=new Spring(0,700f,1f,.5f), radius=new Spring(0,520f,.55f,.3f);
        PressListener pressListener=PressLifecycleProbe.this::onPressChanged;
        long lastFrame=100;
        boolean pressStateLayerEnabled;
        void invalidate(){}
        void setRadius(float value,boolean animated){if(animated)radius.target=value;else radius.snap(value);}
        void setRadius(float left,float right,boolean animated){setRadius(left,animated);}
""" + morph_methods + """
    }
    MorphButton prev=new MorphButton(),next=new MorphButton(),play=new MorphButton(),shuffle=new MorphButton(),repeat=new MorphButton(),pressed;
    MorphButton[] buttons={shuffle,prev,play,next,repeat};
""" + row_methods + """
    static void yes(boolean v,String m){if(!v)throw new AssertionError(m);}
    void test(){
        updateTargets(false);
        play.setPressed(true);
        yes(play.width.target==100 && ticking && pressed==play,"play press");
        next.setPressed(true);
        yes(next.width.target==76 && pressed==next,"second finger");
        next.setEnabled(false);
        yes(!next.isPressed() && pressed==play && play.width.target==100,"disable releases and restores still-held sibling");
        play.onDetachedFromWindow();
        yes(pressed==null && !play.isPressed() && play.width.target==88,"detached button loses press");
        next.setEnabled(true);
        next.setPressed(true);
        onDetachedFromWindow();
        yes(pressed==null && !next.isPressed() && !ticking && removed==1,"row detach releases ownership");
        yes(next.width.value==64 && play.width.value==88 && play.radius.value==44,"rest geometry snapped");
        voiceMode=true;playing=true;updateTargets(false);
        play.setPressed(true);onDetachedFromWindow();
        yes(play.width.value==84 && play.radius.value==27,"voice playing retains its correct idle pill");
    }
    public static void main(String[] args){new PressLifecycleProbe().test();}
}
""")
    subprocess.run(["javac","-d",str(tmp_path),str(tmp_path/"Spring.java"),str(tmp_path/"PressLifecycleProbe.java")],check=True)
    subprocess.run(["java","-cp",str(tmp_path),"PressLifecycleProbe"],check=True)
    assert "playSoundEffect(" not in java_block(morph,"public boolean performClick(")

@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"),reason="requires JDK")
def test_stale_music_transport_and_preview_cannot_control_other_media(tmp_path):
    mini=(C/"PlayerMiniView.java").read_text()
    bar=(C/"PlayerBarView.java").read_text()
    sheet=(C/"PlayerSheet.java").read_text()
    methods=[java_block(s,"private boolean hasCurrentMusic(") for s in (mini,bar,sheet)]
    (tmp_path/"MusicOwnerProbe.java").write_text("""
class MusicOwnerProbe {
    static class MessageObject {
        boolean music;
        int audioProgressSec=99;
        MessageObject(boolean music){this.music=music;}
        boolean isMusic(){return music;}
    }
    static class MediaController {
        static MediaController instance=new MediaController();
        MessageObject current; int play,pause,next,previous;boolean downloading,paused;
        static MediaController getInstance(){return instance;}
        MessageObject getPlayingMessageObject(){return current;}
        boolean isDownloadingCurrentMessage(){return downloading;}
        boolean isMessagePaused(){return paused;}
        void playMessage(MessageObject mo){if(mo!=current)throw new AssertionError();play++;}
        void pauseMessage(MessageObject mo){if(mo!=current)throw new AssertionError();pause++;}
        void playNextMessage(){next++;}
        void playPreviousMessage(){previous++;}
    }
    static class Mini { boolean preview,shown=true;MessageObject current;
""" + methods[0] + """
    }
    static class Bar { static final int VISIBLE=0;int visibility=VISIBLE;MessageObject current;int getVisibility(){return visibility;}
""" + methods[1] + """
    }
    static class Sheet {boolean previewMode,detached,dismissed;MessageObject current;
        boolean isDismissed(){return dismissed;}
""" + methods[2] + "\n" + java_block(sheet,"private void togglePlay(") + "\n" + java_block(sheet,"private void changeTrack(") + """
    }
    static void yes(boolean v,String m){if(!v)throw new AssertionError(m);}
    public static void main(String[] args){
        MessageObject music=new MessageObject(true),later=new MessageObject(true),voice=new MessageObject(false);
        Mini mini=new Mini();Bar bar=new Bar();Sheet sheet=new Sheet();
        MediaController media=MediaController.instance;
        mini.current=bar.current=sheet.current=media.current=music;
        yes(mini.hasCurrentMusic()&&bar.hasCurrentMusic()&&sheet.hasCurrentMusic(),"current music is usable");
        sheet.togglePlay();yes(media.pause==1,"real action");
        media.current=voice;yes(!mini.hasCurrentMusic()&&!bar.hasCurrentMusic()&&!sheet.hasCurrentMusic(),"now voice");sheet.togglePlay();
        media.current=later;yes(!mini.hasCurrentMusic()&&!bar.hasCurrentMusic()&&!sheet.hasCurrentMusic(),"other track not rebound");sheet.togglePlay();
        mini.current=bar.current=sheet.current=later;
        sheet.changeTrack(false,music);yes(media.previous==0&&later.audioProgressSec==99,"stale swipe did not seek another track");
        sheet.changeTrack(true,later);yes(media.next==1,"current cover swipe still works");
        mini.shown=false;bar.visibility=8;sheet.previewMode=true;
        yes(!mini.hasCurrentMusic()&&!bar.hasCurrentMusic()&&!sheet.hasCurrentMusic(),"inactive surfaces");sheet.togglePlay();
        sheet.previewMode=false;sheet.detached=true;sheet.togglePlay();sheet.detached=false;sheet.dismissed=true;sheet.togglePlay();
        yes(media.pause==1&&media.play==0,"no stale action");
    }
}
""")
    subprocess.run(["javac","-d",str(tmp_path),str(tmp_path/"MusicOwnerProbe.java")],check=True)
    subprocess.run(["java","-cp",str(tmp_path),"MusicOwnerProbe"],check=True)
    assert "changeTrack(next, expected)" in java_block(sheet,"private void finishCoverDrag(")
    assert "coverDragMessage = current" in java_block(sheet,"private boolean onCoverTouch(")
    assert "if (hasCurrentMusic()) action.run()" in mini
    assert "if (hasCurrentMusic()) onClose.run()" in bar
    assert "if (hasCurrentMusic()) MediaController.getInstance().playPreviousMessage()" in bar and "if (hasCurrentMusic()) MediaController.getInstance().playNextMessage()" in sheet
    audio=(J/"org/telegram/ui/Components/AudioPlayerAlert.java").read_text()
    layout=java_block(audio,"private void configureVoiceLayout(")
    assert "playing.currentAccount != currentAccount || playing != lastMessageObject) return;" in layout

@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"),reason="requires JDK")
def test_hidden_or_detached_mini_restores_intercept_and_lift(tmp_path):
    mini=(C/"PlayerMiniView.java").read_text()
    method=java_block(mini,"private void cancelActiveDrag(")
    (tmp_path/"MiniDragProbe.java").write_text("""
class MiniDragProbe {
    static class Parent { boolean blocked=true;void requestDisallowInterceptTouchEvent(boolean value){blocked=value;} }
    static class Card { Parent parent=new Parent();boolean pressed=true;Parent getParent(){return parent;}void setPressed(boolean p){pressed=p;} }
    static class Animator { boolean canceled;void cancel(){canceled=true;} }
    Card card=new Card();Animator liftAnimator=new Animator();
    boolean dragging=true;float dragOffset=17,lift=1;
    void setLift(float v){lift=v;}
""" + method + """
    public static void main(String[] args){MiniDragProbe p=new MiniDragProbe();Animator a=p.liftAnimator;
        p.cancelActiveDrag();if(p.dragging||p.dragOffset!=0||p.lift!=0||p.card.pressed||p.card.getParent().blocked||!a.canceled||p.liftAnimator!=null)throw new AssertionError();
        p.cancelActiveDrag();
    }
}
""")
    subprocess.run(["javac","-d",str(tmp_path),str(tmp_path/"MiniDragProbe.java")],check=True)
    subprocess.run(["java","-cp",str(tmp_path),"MiniDragProbe"],check=True)
    for route in ("public void setBottomOnly(","private void setShown(","protected void onDetachedFromWindow("):
        assert "cancelActiveDrag();" in java_block(mini,route)

@pytest.mark.skipif(not shutil.which("javac") or not shutil.which("java"),reason="requires JDK")
def test_music_action_uses_slight_ink_layer_only_while_pressed(tmp_path):
    morph=(C/"MorphButton.java").read_text()
    methods="\n".join(java_block(morph,sig) for sig in (
        "public void setPressStateLayerEnabled(", "public void setPressed(",
        "public void setEnabled(", "protected void onDetachedFromWindow(",
        "private void drawButtonBackground("
    ))
    (tmp_path/"StateLayerProbe.java").write_text("""
class View {
    private boolean pressed,enabled=true;
    Object background,foreground;
    void setPressed(boolean p){pressed=p;}
    boolean isPressed(){return pressed;}
    void setEnabled(boolean e){enabled=e;}
    boolean isEnabled(){return enabled;}
    Object getBackground(){return background;}
    Object getForeground(){return foreground;}
    // Android View clears pressed on ACTION_CANCEL via setPressed(false).
    void cancelTouch(){setPressed(false);}
    protected void onDetachedFromWindow(){}
}
public class StateLayerProbe extends View {
    interface PressListener { void onPressChanged(StateLayerProbe button,boolean pressed); }
    PressListener pressListener;
    boolean pressStateLayerEnabled;
    long lastFrame;
    int invalidations;
    void invalidate(){invalidations++;}
    static class ColorUtils {
        static int setAlphaComponent(int color,int alpha){return (color&0xffffff)|(alpha<<24);}
    }
    static class RectF {
        float l,t,r,b;
        void set(float l,float t,float r,float b){this.l=l;this.t=t;this.r=r;this.b=b;}
    }
    static class Path {
        enum Direction {CW}
        float[] radii;RectF rect;
        void rewind(){}
        void addRoundRect(RectF rect,float[] radii,Direction direction){this.rect=rect;this.radii=radii.clone();}
    }
    static class Paint { int color;void setColor(int c){color=c;} }
    static class Canvas {
        int count;int[] colors=new int[2]; float[] radii;
        void drawPath(Path p,Paint paint){
            colors[count++]=paint.color;radii=p.radii;
            if(p.rect.l!=0||p.rect.t!=0||p.rect.r!=80||p.rect.b!=48)throw new AssertionError("path bounds");
        }
    }
    Paint bgPaint=new Paint();RectF rect=new RectF();Path path=new Path();float[] radii=new float[8];
""" + methods + """
    Canvas draw(int bg,int fg){Canvas c=new Canvas();drawButtonBackground(c,80,48,20,8,bg,fg);return c;}
    static void yes(boolean v,String m){if(!v)throw new AssertionError(m);}
    void test(){
        int ink=0xff203040,bg=0xff604020;
        setPressed(true);
        yes(draw(0,ink).count==0,"default transport has no extra layer");
        setPressed(false);setPressStateLayerEnabled(true);
        yes(draw(bg,ink).count==1&&draw(bg,ink).colors[0]==bg&&draw(0,ink).count==0,"rest colors unchanged");
        int before=invalidations;setPressed(true);
        Canvas c=draw(bg,ink);
        yes(invalidations==before+1&&c.count==2&&c.colors[0]==bg&&c.colors[1]==0x1a203040,"exact 10% current ink and no click required");
        yes(java.util.Arrays.equals(c.radii,new float[]{20,20,8,8,8,8,20,20}),"identical asymmetric radius");
        c=draw(0,ink);yes(c.count==1&&c.colors[0]==0x1a203040,"transparent action renders state layer");
        cancelTouch();yes(draw(0,ink).count==0,"cancel removes layer");
        setPressed(true);setPressed(false);yes(draw(0,ink).count==0,"release removes layer");
        setPressed(true);onDetachedFromWindow();yes(draw(0,ink).count==0,"detach removes layer");
        setPressed(true);setEnabled(false);yes(draw(0,ink).count==0,"disabled button clears layer");
        setEnabled(true);setPressed(true);background=new Object();
        yes(draw(0,ink).count==0,"existing background is not covered by duplicate layer");
        background=null;foreground=new Object();yes(draw(0,ink).count==0,"existing foreground not duplicated");
    }
    public static void main(String[] args){new StateLayerProbe().test();}
}
""")
    subprocess.run(["javac","-d",str(tmp_path),str(tmp_path/"StateLayerProbe.java")],check=True)
    subprocess.run(["java","-cp",str(tmp_path),"StateLayerProbe"],check=True)
    sheet=(C/"PlayerSheet.java").read_text()
    for control in ("likeButton","speedButton","lyricsButton","queueButton","controls.shuffle","controls.repeat"):
        assert f"{control}.setPressStateLayerEnabled(true)" in sheet
    row=(C/"ControlsRow.java").read_text()
    assert "setPressStateLayerEnabled(" not in row  # neither voice nor shared transport opts in
