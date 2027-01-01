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
public void play(){sink.play();} public void pause(){sink.pause();} public void flush(){sink.flush();} public void reset(){sink.reset();}
}""",
        "Harness.java": """import android.os.SystemClock;
import java.nio.*; import com.exteragram.messenger.player.rhythm.RhythmTap;
import androidx.media3.exoplayer.audio.AudioSink;
public class Harness {
    static long position;
    static void expect(boolean b,String label){if(!b)throw new AssertionError(label);}
    static ByteBuffer pcm(){ ByteBuffer b=ByteBuffer.allocate(32768*2).order(ByteOrder.nativeOrder());
        for(int i=0;i<32768;i++)b.putShort((short)(12000*Math.sin(i*2*Math.PI*100/48000))); b.flip(); return b; }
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
        x.beat=1;
        expect(tap.readOrbit(a,x)&&x.beat==0,"cached levels, no duplicate events");
        feed(tap,sink,1365333); expect(tap.readOrbit(a,x)&&tap.read(bg)&&tap.readOrbit(b,y),"orbit does not steal background");
        sink.pause(); expect(!tap.readOrbit(a,x)&&x.energy==0,"pause clears levels");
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
                    str(JAVA / "org/telegram/messenger/FourierTransform.java"), *files], check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "Harness"], check=True, timeout=30)
