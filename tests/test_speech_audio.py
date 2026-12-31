"""Feed known samples through the production decoder with simulated codec events."""
import shutil
import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless/speech'


@pytest.fixture(scope='module')
def speech(tmp_path_factory):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    out = tmp_path_factory.mktemp('speech-audio')
    for name in ['VoskModel.java', 'VoskModels.java', 'AudioPcmDecoder.java']:
        source = (ROOT / name).read_text('utf8')
        source = '\n'.join(s for s in source.splitlines() if not s.startswith(('package ', 'import android.')))
        (out / name).write_text(source, 'utf8')
    (out / 'SystemClock.java').write_text("""package android.os;
public final class SystemClock {public static long elapsedRealtime(){return System.nanoTime()/1000000;}}
""", 'utf8')
    (out / 'LocaleController.java').write_text("""package org.telegram.messenger;
public final class LocaleController {
    public static LocaleController getInstance(){return new LocaleController();}
    public java.util.Locale getCurrentLocale(){return java.util.Locale.getDefault();}
}
""", 'utf8')
    (out / 'Speech.java').write_text('''
import java.util.*;
import java.nio.*;
import java.io.*;
class AudioFormat {static int ENCODING_PCM_FLOAT=4, ENCODING_PCM_16BIT=2;}
class Build { static class VERSION {static int SDK_INT=37;} static class VERSION_CODES {static int N=24;} }
class MediaFormat {
    static String KEY_SAMPLE_RATE="rate",KEY_CHANNEL_COUNT="channels",KEY_PCM_ENCODING="encoding",KEY_MIME="mime";
    int rate=16000;
    boolean containsKey(String key){return true;}
    String getString(String key){return "audio/test";}
    int getInteger(String key){return switch(key){case "rate" -> rate;case "channels" -> 1;default -> 2;};}
}
class MediaExtractor {
    static boolean released;
    void setDataSource(String path){} int getTrackCount(){return 1;}
    MediaFormat getTrackFormat(int i){return new MediaFormat();}
    void selectTrack(int n){} void release(){released=true;}
    int readSampleData(ByteBuffer b,int offset){return -1;}
    long getSampleTime(){return 0;}void advance(){}
}
class MediaCodec {
    static boolean failRelease,change;
    static final int BUFFER_FLAG_END_OF_STREAM=4,INFO_OUTPUT_FORMAT_CHANGED=-2;
    static class BufferInfo{int size,offset,flags;}
    static MediaCodec createDecoderByType(String mime){return new MediaCodec();}
    void configure(MediaFormat f,Object a,Object b,int c){} void start(){} void stop(){}
    void release(){if(failRelease)throw new IllegalStateException();}
    int dequeueInputBuffer(long timeout){return 0;}
    ByteBuffer getInputBuffer(int i){return ByteBuffer.allocate(4);}
    void queueInputBuffer(int i,int a,int b,long time,int flags){}
    int step;
    int dequeueOutputBuffer(BufferInfo info,long timeout){
        step++;
        if(step==2 && change)return INFO_OUTPUT_FORMAT_CHANGED;
        info.size=8; info.flags=step>1?4:0;
        return step;
    }
    ByteBuffer getOutputBuffer(int index){
        ByteBuffer samples=ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        for(int i=1;i<=4;i++)samples.putShort((short)(index==1?i:i+4));
        return samples.flip();
    }
    void releaseOutputBuffer(int index,boolean render){}
    MediaFormat getOutputFormat(){MediaFormat f=new MediaFormat();f.rate=32000;return f;}
}
public class Speech {
    public static void main(String[] args)throws Exception{
        switch(args[0]){
            case "kazakh" -> {var m=VoskModels.forCurrentLocale("kk","KZ");assert m!=null && m.code.equals("kz");}
            case "india" -> {
                Locale.setDefault(Locale.forLanguageTag("tr-TR"));
                assert VoskModels.forCurrentLocale("en","IN").code.equals("en-in");
            }
            case "wav" -> {
                File target=File.createTempFile("voice-", ".wav");
                AudioPcmDecoder.decodeWav("test",target);
                byte[] bytes=java.nio.file.Files.readAllBytes(target.toPath());
                target.delete();
                var wav=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
                assert new String(bytes,0,4).equals("RIFF") && wav.getInt(4)==bytes.length-8;
                assert new String(bytes,8,8).equals("WAVEfmt ") && wav.getShort(20)==1 && wav.getShort(22)==1;
                assert wav.getInt(24)==16000 && wav.getInt(28)==32000 && wav.getShort(34)==16;
                assert new String(bytes,36,4).equals("data") && wav.getInt(40)==16;
                for(int i=0;i<8;i++)assert wav.getShort(44+2*i)==i+1;
            }
            case "format", "plain" -> {
                MediaCodec.change=args[0].equals("format");
                var sink=new ByteArrayOutputStream();
                AudioPcmDecoder.decode("test",sink::write);
                var pcm=ByteBuffer.wrap(sink.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
                short[] result=new short[pcm.remaining()];pcm.get(result);
                short[] expected=MediaCodec.change?new short[]{1,2,3,4,5,7}:new short[]{1,2,3,4,5,6,7,8};
                assert Arrays.equals(result,expected):Arrays.toString(result);
            }
            case "release" -> {
                MediaCodec.failRelease=true;
                try { AudioPcmDecoder.decode("test",b->{}); } catch(IllegalStateException expected){}
                assert MediaExtractor.released:"extractor still open";
            }
        }
    }
}
''', 'utf8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', out, *out.glob('*.java')], check=True)
    return out


@pytest.mark.parametrize('scenario', ['plain', 'format', 'release', 'kazakh', 'india', 'wav'])
def test_speech_audio(speech, scenario):
    subprocess.run(['java', '-ea', '-cp', speech, 'Speech', scenario], check=True)
