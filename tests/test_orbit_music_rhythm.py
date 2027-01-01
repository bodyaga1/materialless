"""Actual PCM FFT, independent visualizer cursors, and owner-token lifecycle."""
from pathlib import Path
import shutil
import subprocess
import pytest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
RHYTHM = JAVA / "com/exteragram/messenger/player/rhythm"


def test_pcm_music_orbit_independent_readers(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    stubs = {
        "android/os/SystemClock.java": """package android.os;
public class SystemClock {public static long now; public static long elapsedRealtimeNanos(){return now;}}""",
        "androidx/annotation/NonNull.java": "package androidx.annotation; public @interface NonNull {}",
        "androidx/annotation/OptIn.java": "package androidx.annotation; public @interface OptIn {Class<?> markerClass();}",
        "androidx/media3/common/util/UnstableApi.java": "package androidx.media3.common.util; public @interface UnstableApi {}",
        "androidx/media3/common/C.java": """package androidx.media3.common; public class C {
public static final long TIME_UNSET=-9223372036854775807L; public static final int ENCODING_PCM_16BIT=2, ENCODING_PCM_FLOAT=4, ENCODING_INVALID=0;}""",
        "androidx/media3/common/PlaybackParameters.java": "package androidx.media3.common; public class PlaybackParameters {public float speed=1;}",
        "androidx/media3/common/audio/AudioProcessor.java": "package androidx.media3.common.audio; public interface AudioProcessor {}",
        "androidx/media3/exoplayer/audio/TeeAudioProcessor.java": """package androidx.media3.exoplayer.audio;
import java.nio.ByteBuffer; import androidx.media3.common.audio.AudioProcessor;
public class TeeAudioProcessor implements AudioProcessor {
public TeeAudioProcessor(AudioBufferSink s){} public interface AudioBufferSink {void flush(int s,int c,int e); void handleBuffer(ByteBuffer b);}
}""",
        "androidx/media3/exoplayer/audio/AudioSink.java": """package androidx.media3.exoplayer.audio;
import java.nio.ByteBuffer; import androidx.media3.common.PlaybackParameters;
public interface AudioSink {
long CURRENT_POSITION_NOT_SET=Long.MIN_VALUE;
class InitializationException extends Exception {} class WriteException extends Exception {}
default boolean handleBuffer(ByteBuffer b,long t,int n) throws InitializationException,WriteException {return true;}
default long getCurrentPositionUs(boolean e){return 0;}
default void setPlaybackParameters(PlaybackParameters p){}
default void setVolume(float v){}
default void play(){} default void pause(){} default void flush(){} default void reset(){}
}""",
        "androidx/media3/exoplayer/audio/ForwardingAudioSink.java": """package androidx.media3.exoplayer.audio;
import java.nio.ByteBuffer; import androidx.media3.common.PlaybackParameters;
public class ForwardingAudioSink implements AudioSink {
private final AudioSink sink;
public ForwardingAudioSink(AudioSink s){sink=s;}
public boolean handleBuffer(ByteBuffer b,long t,int n) throws InitializationException,WriteException {return sink.handleBuffer(b,t,n);}
public long getCurrentPositionUs(boolean e){return sink.getCurrentPositionUs(e);}
public void setPlaybackParameters(PlaybackParameters p){sink.setPlaybackParameters(p);}
public void setVolume(float v){sink.setVolume(v);}
public void play(){sink.play();} public void pause(){sink.pause();} public void flush(){sink.flush();} public void reset(){sink.reset();}
}""",
        "app/exteraless/badges/PulseHarness.java": """package app.exteraless.badges;
import com.exteragram.messenger.player.rhythm.RhythmTap;
import org.telegram.ui.Stars.ProfileGiftOrbit;
public class PulseHarness {
    static void expect(boolean b,String label){if(!b)throw new AssertionError(label);}
    static RhythmTap.State beat(float rms,float bpm,float volume){
        RhythmTap.State s=new RhythmTap.State();s.rms=s.onsetRms=rms;s.beat=1f;s.bass=.9f;s.energy=.8f;s.bpm=bpm;s.volume=volume;
        return s;
    }
    static void step(SealRhythmEnvelope e,RhythmTap.State s,float gain){e.advance(true,s,gain,.016);}
    static float peak(float rms,float volume,float system){
        SealRhythmEnvelope e=new SealRhythmEnvelope();RhythmTap.State s=beat(rms,120,volume);
        step(e,s,system);s.clearEvents();float peak=e.pulse();
        for(int i=0;i<8;i++){step(e,s,system);peak=Math.max(peak,e.pulse());}
        return peak;
    }
    static float tail(float bpm,float speed){
        SealRhythmEnvelope e=new SealRhythmEnvelope();RhythmTap.State s=beat(.25f,bpm,1);s.speed=speed;
        step(e,s,1);s.clearEvents();s.rms=.02f;s.bass=s.energy=0f;
        for(int i=0;i<10;i++)step(e,s,1);
        return e.pulse();
    }
    static void classic(){
        // Native bubbles enlarge in actual physical geometry, not only in drawing.
        for(int w:new int[]{280,320,392})for(int pos=0;pos<3;pos++)for(int count=1;count<=8;count++){
            SealOrbitGeometry g=new SealOrbitGeometry();
            float size=pos==1?120:88, x=pos==0?32:pos==1?(w-size)/2f:w-32-size;
            float y=pos==1?32:28, fitBottom=pos==1?254:176;
            expect(g.fit(x,y,size,size,12,3,w-12,fitBottom,24,2,count),"fit");
            g.setPlayfield(pos==1?352:274,pos!=1,12,fitBottom-24,2);
            ProfileGiftOrbit.Body[] bodies=new ProfileGiftOrbit.Body[count];
            for(int i=0;i<count;i++)bodies[i]=new ProfileGiftOrbit.Body();
            for(int frame=0;frame<180;frame++){
                float pulse=(float)(.5+.5*Math.sin(frame*.2));
                ProfileGiftOrbit.Body held=frame>=60&&frame<100?bodies[0]:null;
                if(held!=null){held.x=g.left+(g.right-g.left)*((frame%9)/8f);held.y=g.top+(g.bottom-g.top)*((frame%5)/4f);}
                g.step(bodies,count,held,frame*.016,.016f,true,pulse);
                for(var b:bodies){expect(Math.abs(b.radius-g.halfSize*(1+.22f*pulse))<.001,"radius");
                    expect(b.x-b.radius>=g.left-.01&&b.x+b.radius<=g.right+.01&&b.y-b.radius>=g.top-.01&&b.y+b.radius<=g.bottom+.01,"wall");}
                for(int i=0;i<count;i++)for(int j=i+1;j<count;j++){
                    var a=bodies[i];var b=bodies[j];
                    expect(Math.hypot(a.x-b.x,a.y-b.y)+.08>=a.radius+b.radius,"pulse overlap count="+count+" frame="+frame+" overlap="+(a.radius+b.radius-Math.hypot(a.x-b.x,a.y-b.y)));
                }
            }
            g.step(bodies,count,null,3,.016f,false,1f);
            expect(Math.abs(bodies[0].radius-g.halfSize)<.001,"reduced motion is static");
        }
    }
    public static void main(String[] args){
        float loud=peak(.25f,1,1), quiet=peak(.012f,1,1), low=peak(.25f,.2f,1);
        expect(loud>.75f&&quiet<loud*.4f&&low<loud*.65f,"actual loudness "+loud+" "+quiet+" "+low);
        expect(peak(.25f,1,.2f)<loud*.65f,"system media volume");
        expect(peak(.25f,0,1)==0&&peak(.25f,1,0)==0&&peak(0,1,1)==0,"mute and silence");
        expect(tail(75,1)>tail(180,1)+.10f,"fast track releases before its next beat");
        expect(tail(0,.5f)>tail(0,2f)+.10f,"playback speed fallback when tempo not locked");
        SealRhythmEnvelope e=new SealRhythmEnvelope();RhythmTap.State s=beat(.25f,120,1);step(e,s,1);
        expect(e.pulse()>.45f,"audible kick within one display frame");
        e.advance(false,s,1,.016);expect(e.pulse()==0,"pause/reset");
        s.rms=0;s.clearEvents();for(int i=0;i<120;i++)step(e,s,1);expect(e.pulse()==0,"no simulated beat in silence");
        classic();
    }
}
""",
        "Harness.java": """import android.os.SystemClock;
import java.nio.*; import com.exteragram.messenger.player.rhythm.RhythmTap;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.common.PlaybackParameters;
public class Harness {
    static long position; static int amplitude=12000;
    static void expect(boolean b,String label){if(!b)throw new AssertionError(label);}
    static ByteBuffer pcm(){ ByteBuffer b=ByteBuffer.allocate(32768*2).order(ByteOrder.nativeOrder());
        for(int i=0;i<32768;i++)b.putShort((short)(amplitude*Math.sin(i*2*Math.PI*100/48000))); b.flip(); return b; }
    static AudioSink sink(RhythmTap tap){ return tap.wrap(new AudioSink(){ public long getCurrentPositionUs(boolean e){return position;}}); }
    static void feed(RhythmTap tap,AudioSink sink,long pts) throws Exception {
        ByteBuffer b=pcm(); sink.handleBuffer(b,pts,1); tap.handleBuffer(b); expect(b.position()==0,"PCM consumed by analyzer");
        position=pts+550000; sink.getCurrentPositionUs(false);
    }
    public static void main(String[] args) throws Exception {
        Object source=new Object(), a=new Object(), b=new Object();
        RhythmTap.setMusicSource(source);
        RhythmTap tap=new RhythmTap(source); AudioSink sink=sink(tap);
        tap.flush(48000,1,2); sink.play(); feed(tap,sink,0);
        expect(RhythmTap.getCurrent()==null,"no FFT source without consumer");
        RhythmTap.setOrbitConsumer(a,true); RhythmTap.setOrbitConsumer(b,true); RhythmTap.setEnabled(true);
        feed(tap,sink,682666);
        RhythmTap.State bg=new RhythmTap.State(), x=new RhythmTap.State(), y=new RhythmTap.State();
        expect(tap.read(bg),"background receives PCM");
        expect(tap.readOrbit(a,x)&&tap.readOrbit(b,y),"background does not steal orbit samples");
        expect(x.bass>0&&x.bass==bg.bass&&x.bass==y.bass,"actual FFT bass from generated test sine");
        expect(x.rms>0.20f&&x.rms<0.30f&&x.rms==y.rms,"absolute PCM RMS");
        float loud=x.rms;
        sink.setVolume(.25f); PlaybackParameters params=new PlaybackParameters();params.speed=1.5f;sink.setPlaybackParameters(params);
        expect(tap.readOrbit(a,x)&&x.volume==.25f&&x.speed==1.5f,"player volume and speed are live even on cached samples");
        x.beat=1;
        expect(tap.readOrbit(a,x)&&x.beat==0,"cached levels, no duplicate events");
        amplitude=1200;
        feed(tap,sink,1365333); expect(tap.readOrbit(a,x)&&tap.read(bg)&&tap.readOrbit(b,y),"orbit does not steal background");
        expect(x.rms<loud*.2f&&x.rms>loud*.07f,"quiet PCM retains true lower amplitude");
        sink.setVolume(0); expect(tap.readOrbit(a,x)&&x.volume==0,"muted sink gain");
        sink.pause(); expect(!tap.readOrbit(a,x)&&x.energy==0&&x.rms==0&&x.volume==0,"pause clears levels");
        sink.play(); SystemClock.now=2_000_000_000L;
        expect(!tap.readOrbit(b,y),"stale sink position rejected");
        Object newSource=new Object(); RhythmTap.setMusicSource(newSource);
        feed(tap,sink,2048000); expect(RhythmTap.getCurrent()==null&&!tap.readOrbit(a,x),"old source cannot republish");
        RhythmTap next=new RhythmTap(newSource); AudioSink newSink=sink(next); next.flush(48000,1,2); newSink.play();
        feed(next,newSink,0); expect(next==RhythmTap.getCurrent()&&next.readOrbit(a,x),"new music source");
        RhythmTap.clearMusicSource(source); expect(next==RhythmTap.getCurrent(),"old player release leaves new source");
        newSink.flush(); expect(!next.readOrbit(a,x),"seek clears cached levels");
        RhythmTap.setOrbitConsumer(a,false); RhythmTap.setOrbitConsumer(b,false); RhythmTap.setEnabled(false);
        feed(next,newSink,500000); expect(RhythmTap.getCurrent()==null,"last consumer off");
    }
}
""",
    }
    files = []
    for name, body in stubs.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body)
        files.append(str(path))
    subprocess.run([javac, "-d", str(tmp_path), str(RHYTHM / "RhythmTap.java"),
                    str(RHYTHM / "RhythmAnalyzer.java"),
                    str(JAVA / "org/telegram/messenger/FourierTransform.java"),
                    str(JAVA / "app/exteraless/badges/SealRhythmEnvelope.java"),
                    str(JAVA / "app/exteraless/badges/SealOrbitGeometry.java"),
                    str(JAVA / "org/telegram/ui/Stars/ProfileGiftOrbit.java"), *files], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "Harness"], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "app.exteraless.badges.PulseHarness"], check=True, timeout=30)
