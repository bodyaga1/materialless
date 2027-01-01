"""Execute actual voice seek controller and M3E presentation logic without playing audio."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"
CONTROLLER = (ROOT / "org/telegram/messenger/MediaController.java").read_text()
PLAYER = (ROOT / "org/telegram/ui/Components/AudioPlayerAlert.java").read_text()
WAVE = (ROOT / "app/exteraless/player/WavySeekBar.java").read_text()


def run_java(tmp_path, name, source):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    target = tmp_path / (name + ".java")
    target.write_text(source)
    subprocess.run([javac, "-d", str(tmp_path), str(target)], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), name], check=True, timeout=20)


def test_paused_voice_controls_commit_native_position_and_publish_it(tmp_path):
    controller_methods = "\n".join(java_block(CONTROLLER, signature) for signature in (
        "private boolean isSamePlayingMessage(", "private boolean seekVoicePositionMs(",
        "public boolean seekVoiceProgress(", "public boolean seekVoiceBy(", "public void seekShift("))
    ui = java_block(PLAYER, "private void seekVoiceBy(int deltaMs)")
    run_java(tmp_path, "PausedVoiceProbe", r'''
import java.util.*;
public class PausedVoiceProbe {
    static void check(boolean yes){if(!yes)throw new AssertionError();}
    static void position(MessageObject m,long pos){
        if(m.audioPositionMs!=pos || m.audioProgressSec!=(int)(pos/1000))
            throw new AssertionError(m.audioPositionMs+" seconds="+m.audioProgressSec+" expected "+pos);
        check(Math.abs(m.audioProgress-pos/(float)m.audioDurationMs)<.00001f);
    }
    static class MessageObject {
        int currentAccount=1,id=101;
        long dialog=42,eventId=0,audioPositionMs,audioDurationMs;
        int audioProgressSec,audioPlayerDuration;
        float audioProgress;
        boolean voice=true;
        boolean isVoice(){return voice;}
        int getId(){return id;}
        long getDialogId(){return dialog;}
    }
    static class C { static final long TIME_UNSET=-9223372036854775807L; }
    static class FileLog {static void e(Exception x){}}
    static class Utilities {static float clamp01(float x){return Math.max(0,Math.min(1,x));}}
    static class CastSync {static long pos;static void seekTo(long value){pos=value;}}
    static class NotificationCenter {
        static final int messagePlayingDidSeek=1,messagePlayingProgressDidChanged=2;
        static List<Integer> events=new ArrayList<>();
        static Screen screen;
        static NotificationCenter getInstance(int account){check(account==1);return new NotificationCenter();}
        void postNotificationName(int event,Object... args){
            events.add(event);
            MessageObject current=MediaController.instance.playingMessageObject;
            if(event==messagePlayingProgressDidChanged){
                check((Integer)args[0]==current.id);
                position(current,MediaController.instance.audioPlayer.actual);
                if(screen!=null)screen.updateProgress(current);
            }
        }
    }
    static class AudioPlayer {
        long duration=26548,reported=9000,actual=9000;
        int seeks,plays;
        boolean fail;
        long getDuration(){return duration;}
        long getCurrentPosition(){return reported;}
        void seekTo(long x){if(fail)throw new IllegalStateException();seeks++;actual=x;}
        void play(){plays++;reported=actual;}
    }
    static class MediaController {
        static MediaController instance=new MediaController();
        static MediaController getInstance(){return instance;}
        AudioPlayer audioPlayer=new AudioPlayer();
        MessageObject playingMessageObject=new MessageObject();
        boolean isPaused=true,ignorePlayerUpdate;
        long lastProgress;
        float seekToProgressPending;
        MessageObject getPlayingMessageObject(){return playingMessageObject;}
'''+controller_methods+r'''
    }
    static class Button {boolean enabled=true;boolean isEnabled(){return enabled;}}
    static class SeekBar {
        boolean dragging,armed;
        int animationStarts;
        boolean isDragging(){return dragging;}
        void animateNextSeek(){armed=true;}
        void cancelNextSeekAnimation(){armed=false;}
        void setProgress(float value){if(armed){animationStarts++;armed=false;}}
    }
    static class Screen {
        SeekBar voiceSeekBar=new SeekBar();
        Button playButton=new Button();
        int currentAccount=1;
        MessageObject lastMessageObject=MediaController.instance.playingMessageObject;
        boolean dismissed;
        int updated;
        boolean isDismissed(){return dismissed;}
        void updateProgress(MessageObject m){updated++;voiceSeekBar.setProgress(m.audioProgress);}
'''+ui+r'''
    }
    public static void main(String[] args) {
        MediaController media=MediaController.instance;
        MessageObject m=media.playingMessageObject;
        AudioPlayer audio=media.audioPlayer;
        Screen screen=new Screen();NotificationCenter.screen=screen;
        screen.seekVoiceBy(5000);position(m,14000);
        screen.seekVoiceBy(5000);position(m,19000); // stale reported position still says 9000
        screen.seekVoiceBy(-5000);position(m,14000);
        check(media.isPaused && audio.plays==0 && screen.voiceSeekBar.animationStarts==3);
        check(NotificationCenter.events.equals(List.of(1,2,1,2,1,2)));
        check(CastSync.pos==14000 && media.lastProgress==14000);
        screen.seekVoiceBy(5000);screen.seekVoiceBy(5000);screen.seekVoiceBy(5000);
        position(m,audio.duration-1);check(media.isPaused && audio.plays==0);
        check(media.seekVoiceProgress(m,.5f));position(m,13274);
        screen.seekVoiceBy(-50000);position(m,0);
        screen.seekVoiceBy(5000);position(m,5000);
        check(media.seekVoiceProgress(m,1f));position(m,audio.duration-1);
        int calls=audio.seeks;
        screen.currentAccount=2;screen.seekVoiceBy(-5000);check(audio.seeks==calls);
        screen.currentAccount=1;screen.voiceSeekBar.dragging=true;screen.seekVoiceBy(-5000);check(audio.seeks==calls);
        screen.voiceSeekBar.dragging=false;screen.playButton.enabled=false;screen.seekVoiceBy(-5000);check(audio.seeks==calls);
        screen.playButton.enabled=true;
        MessageObject stale=new MessageObject();stale.currentAccount=2;
        check(!media.seekVoiceBy(stale,5000) && audio.seeks==calls);
        check(!media.seekVoiceProgress(m,Float.NaN));
        audio.fail=true;screen.seekVoiceBy(-5000);audio.fail=false;
        check(!screen.voiceSeekBar.armed && audio.seeks==calls);
        position(m,audio.duration-1);
        audio.duration=C.TIME_UNSET;screen.seekVoiceBy(-5000);check(audio.seeks==calls);
        audio.duration=26548;
        screen.seekVoiceBy(-5000);position(m,21547);
        audio.play();media.isPaused=false;check(audio.reported==21547&&audio.plays==1);
        media.seekShift(-5000);position(m,16547);
        m.voice=false;audio.reported=1000;int before=NotificationCenter.events.size();
        media.seekShift(-5000);check(audio.actual==0&&NotificationCenter.events.size()==before);
    }
}
''')


def test_discrete_morph_rebases_repeat_seeks_but_direct_drag_is_immediate(tmp_path):
    methods = "\n".join(java_block(WAVE, signature) for signature in (
        "public void useMaterialWave()", "private static float clampProgress(",
        "public void animateNextSeek()", "public void cancelNextSeekAnimation()",
        "private void clearSeekAnimation()", "public void resetProgress(", "public void bindMessageProgress(",
        "private boolean canAnimateSeek()", "private void beginSeek(", "private float renderedProgress(",
        "public void setProgress(", "public float getProgress()", "public boolean isDragging()",
        "private float left()", "private float right()", "private float progressAt(",
        "public boolean onTouchEvent(", "void cancelDrag()", "public void setFrozen(",
        "public void setPlaying(", "public void setEnabled(",
    )).replace("super.onTouchEvent(event)", "false").replace("@Override ", "").replace("super.setEnabled(enabled)", "enabledState=enabled")
    run_java(tmp_path, "VoiceSeekMotionProbe", r'''
public class VoiceSeekMotionProbe {
    static final float TAU=(float)(Math.PI*2);
    static final long SEEK_DURATION_MS=180,MESSAGE_TRANSITION_MS=260;
    float maxAmplitude,wavelengthDp,phaseSpeed,progress,dragProgress,seekFrom,tapFrom,downX,lastRenderedProgress;
    int touchSlop=5;
    boolean materialWave,frozen,animateNextSeek,seekAnimating,tapPending,dragging,playing,messageTransition,hasRenderedProgress,pendingMessageTarget,enabledState=true;
    long seekStart,lastFrame;
    static class SystemClock {static long now=1000;static long elapsedRealtime(){return now;}}
    static class app {static class exteraless {static class appearance {static class MaterialMotion {
        static boolean on=true;static boolean enabled(){return on;}
    }}}}
    static int dp(float v){return Math.round(v);}
    int getWidth(){return 206;}
    void invalidate(){}
    boolean isEnabled(){return enabledState;}
    static class Parent {void requestDisallowInterceptTouchEvent(boolean b){}}
    Parent getParent(){return null;}
    static class HapticFeedbackConstants {static final int KEYBOARD_TAP=0;}
    void performHapticFeedback(int n){}
    static class MotionEvent {
        static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3;
        final int action;final float x;
        MotionEvent(int a,float x){action=a;this.x=x;}
        int getActionMasked(){return action;}float getX(){return x;}
    }
    static class Delegate {
        float target;boolean committed;int ends;
        void onSeekStart(){}void onSeekMove(float p){}
        void onSeekEnd(float p,boolean c){target=p;committed=c;ends++;}
    }
    Delegate delegate=new Delegate();
'''+methods+r'''
    static void same(float a,float b){if(Math.abs(a-b)>.0001f)throw new AssertionError(a+" != "+b);}
    static void check(boolean x){if(!x)throw new AssertionError();}
    float frame(long t){SystemClock.now=t;return renderedProgress(t);}
    float drawn(long t){
        float p=frame(t);if(!frozen){hasRenderedProgress=true;lastRenderedProgress=p;}
        return p;
    }
    void touch(int action,float progress){onTouchEvent(new MotionEvent(action,3+progress*200));}
    public static void main(String[] args){
        VoiceSeekMotionProbe p=new VoiceSeekMotionProbe();p.useMaterialWave();
        p.setProgress(.2f);p.animateNextSeek();p.setProgress(.6f);
        same(p.getProgress(),.6f);same(p.frame(1000),.2f);
        float halfway=p.frame(1090);check(halfway>.2f&&halfway<.6f);
        p.animateNextSeek();p.setProgress(.1f);same(p.frame(1090),halfway);
        check(p.frame(1150)<halfway);
        p.setProgress(.12f);
        same(p.frame(1270),.12f);check(!p.seekAnimating);
        p.setProgress(.13f);same(p.frame(1280),.13f);
        p.touch(MotionEvent.ACTION_DOWN,.7f);same(p.frame(1280),.13f);
        p.touch(MotionEvent.ACTION_UP,.7f);same(p.getProgress(),.7f);same(p.delegate.target,.7f);
        check(p.delegate.committed);same(p.frame(1280),.13f);
        check(p.frame(1340)>.13f);
        same(p.frame(1460),.7f);
        p.touch(MotionEvent.ACTION_DOWN,.7f);
        p.touch(MotionEvent.ACTION_MOVE,.25f);same(p.frame(1460),.25f);
        p.touch(MotionEvent.ACTION_UP,.1f);same(p.frame(1460),.1f);same(p.delegate.target,.1f);
        p.touch(MotionEvent.ACTION_DOWN,.6f);p.touch(MotionEvent.ACTION_CANCEL,.6f);
        check(!p.delegate.committed);same(p.frame(1460),.1f);
        app.exteraless.appearance.MaterialMotion.on=false;
        p.animateNextSeek();p.setProgress(.9f);same(p.frame(1470),.9f);
        p=new VoiceSeekMotionProbe();p.setProgress(.3f);
        app.exteraless.appearance.MaterialMotion.on=true;
        p.touch(MotionEvent.ACTION_DOWN,.8f);same(p.frame(1470),.8f);
        p.touch(MotionEvent.ACTION_UP,.8f);same(p.getProgress(),.8f);

        // Message switch starts from the actual last displayed fraction, even if an old
        // reset event has already synchronously overwritten the authoritative target.
        p=new VoiceSeekMotionProbe();p.useMaterialWave();
        p.bindMessageProgress(.42f);same(p.drawn(2000),.42f);
        p.setProgress(0f);same(p.getProgress(),0f);same(p.frame(2000),.42f);
        p.bindMessageProgress(.83f);same(p.getProgress(),.83f);same(p.frame(2000),.42f);
        float visible=p.drawn(2065);check(visible>.42f&&visible<.83f);
        // Rapid skip occurs between draw frames; exact visible coordinate wins, not an extrapolation.
        SystemClock.now=2095;
        p.bindMessageProgress(.1f);same(p.frame(2095),visible);
        check(p.drawn(2200)<visible);
        p.setProgress(.105f);same(p.getProgress(),.105f);
        same(p.drawn(2355),.105f);check(!p.seekAnimating);

        p.bindMessageProgress(0f);float beforeResume=p.drawn(2420);
        // A saved resume position may become known after binding and after a few frames.
        p.setProgress(.72f);same(p.frame(2420),beforeResume);same(p.getProgress(),.72f);
        p.setPlaying(true);p.setPlaying(false);same(p.drawn(2680),.72f);
        p.setPlaying(true);same(p.drawn(2690),.72f);

        // When the transfer plate hides the disabled wave, do not erase the old drawn fraction.
        p.bindMessageProgress(.2f);p.setEnabled(false);check(p.seekAnimating&&p.hasRenderedProgress);
        SystemClock.now=3100;p.setEnabled(true);
        same(p.frame(3100),.72f);same(p.getProgress(),.2f);
        float sinceDownload=p.drawn(3150);p.setProgress(.75f);
        same(p.frame(3150),sinceDownload);same(p.drawn(3410),.75f);

        // A track switch revokes the old gesture without committing an old seek on release.
        p.touch(MotionEvent.ACTION_DOWN,.45f);p.touch(MotionEvent.ACTION_MOVE,.5f);
        same(p.drawn(3420),.5f);int ends=p.delegate.ends;
        p.bindMessageProgress(.25f);check(!p.dragging&&!p.delegate.committed&&p.delegate.ends==ends+1);
        p.touch(MotionEvent.ACTION_UP,.95f);check(p.delegate.ends==ends+1);
        same(p.frame(3420),.5f);same(p.drawn(3680),.25f);

        // Both initial positions zero: the first actual resume update still morphs instead of jumping.
        p=new VoiceSeekMotionProbe();p.useMaterialWave();p.bindMessageProgress(0);same(p.drawn(4000),0);
        p.bindMessageProgress(0);check(!p.seekAnimating&&p.pendingMessageTarget);
        SystemClock.now=4320;p.setProgress(.65f);same(p.frame(4320),0);
        same(p.drawn(4580),.65f);
        app.exteraless.appearance.MaterialMotion.on=false;
        p.bindMessageProgress(.1f);same(p.drawn(4590),.1f);check(!p.seekAnimating);
        app.exteraless.appearance.MaterialMotion.on=true;
        p.bindMessageProgress(.9f);check(p.seekAnimating);
        p.setFrozen(true);check(!p.seekAnimating&&!p.hasRenderedProgress);
        p.bindMessageProgress(.3f);same(p.frame(5000),.3f);
        p.setFrozen(false);same(p.drawn(5010),.3f);
    }
}
''')


def test_player_entry_wires_only_voice_motion_and_account_safe_controls():
    configure = java_block(PLAYER, "private void configureVoiceLayout(")
    assert "voiceTransport.prev.setOnClickListener(v -> seekVoiceBy(-5000))" in configure
    assert "voiceTransport.next.setOnClickListener(v -> seekVoiceBy(5000))" in configure
    assert "seekVoiceProgress(playing, progress)" in configure
    playing = java_block(PLAYER, "private void updateVoicePlaying(")
    assert "voiceTransport.prev.setEnabled(playButton.isEnabled())" in playing
    assert "voiceTransport.next.setEnabled(playButton.isEnabled())" in playing
    update = java_block(PLAYER, "private void updateTitle(boolean shutdown)")
    assert "voiceSeekBar.bindMessageProgress(messageObject.audioProgress)" in update
    assert update.index("voiceSeekBar.bindMessageProgress(") < update.index("lastMessageObject = messageObject;")
    assert "voiceSeekBar.setEnabled(false)" not in update
    progress = java_block(PLAYER, "private void updateProgress(MessageObject messageObject, boolean animated)")
    assert "messageObject != lastMessageObject" in progress and "messageObject != MediaController.getInstance().getPlayingMessageObject()" in progress
    notify = java_block(PLAYER, "public void didReceivedNotification(")
    assert "(Integer) args[0] != messageObject.getId()" in notify
    assert "lastRenderedProgress = p;" in java_block(WAVE, "protected void onDraw(")
    assert "seekAnimating || amplitude > 0f" in java_block(WAVE, "protected void onDraw(")
