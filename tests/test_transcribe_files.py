"""Use a stub media extractor and an in-memory request sink, with real cache files."""
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

SOURCE = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/tw/nekomimi/nekogram/helpers/TranscribeHelper.java'


@pytest.fixture(scope='module')
def audio_files(tmp_path_factory):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    out = tmp_path_factory.mktemp('transcribe-files')
    source = SOURCE.read_text('utf8')
    harness = '''
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.function.BiConsumer;
class FileLog { static void e(Throwable error){} }
class AndroidUtilities { static File getCacheDir(){return new File(".");} }
class MediaFormat {
    static final String KEY_MIME="mime";
    String getString(String key){return "audio/aac";}
}
class MediaCodec { static class BufferInfo {int size,offset,flags;long presentationTimeUs;} }
class MediaExtractor {
    static boolean released;
    void setDataSource(String path) throws IOException { if(Files.size(Path.of(path))==0)throw new IOException("empty"); }
    int getTrackCount(){return 1;}
    MediaFormat getTrackFormat(int i){return new MediaFormat();}
    void selectTrack(int index){} int readSampleData(ByteBuffer buf,int i){return -1;}
    void advance(){} long getSampleTime(){return 0;} void release(){released=true;}
}
class MediaMuxer {
    static class OutputFormat { static int MUXER_OUTPUT_MPEG_4; }
    static boolean fail, released;
    MediaMuxer(String target,int format)throws IOException{Files.writeString(Path.of(target),"sound");}
    int addTrack(MediaFormat f){return 0;} void start(){} void stop(){if(fail)throw new IllegalStateException("muxer");}
    void release(){released=true;} void writeSampleData(int i,ByteBuffer b,MediaCodec.BufferInfo t){}
}
public class Audio {
    static final long MAX_CLOUD_AUDIO_BYTES = 32L * 1024 * 1024;
    // EXTRACT
    static byte[] uploaded;
    static void send(String path, boolean video, BiConsumer<String,Exception> callback){
        File audio=null;
        try {
            audio=prepareAudio(path,video);
            uploaded=Files.readAllBytes(audio.toPath()); // only tiny fixture
        } catch(Exception e) { callback.accept(null,e); }
        finally { if(video&&audio!=null)audio.delete(); }
    }
    public static void main(String[] args)throws Exception{
        Files.writeString(Path.of("sample.mp4"),args[0].equals("empty")?"":"video");
        Files.writeString(Path.of("sample.mp4.m4a"),"prior");
        MediaMuxer.fail=args[0].equals("muxer");
        int[] errors={0};
        send("sample.mp4",true,(s,e)->{if(e!=null)errors[0]++;});
        if(args[0].equals("success"))assert "sound".equals(new String(uploaded))&&errors[0]==0;
        else assert errors[0]==1&&uploaded==null:"used old audio or whole video";
        assert MediaExtractor.released && (args[0].equals("empty")||MediaMuxer.released):"unreleased media";
        assert Files.readString(Path.of("sample.mp4.m4a")).equals("prior"):"replaced unrelated file";
        assert new File(".").listFiles((dir,name)->name.endsWith(".m4a")).length==1:"temp file left";
        File oversized=new File("oversized.ogg");
        try(RandomAccessFile r=new RandomAccessFile(oversized,"rw")) { r.setLength(MAX_CLOUD_AUDIO_BYTES+1); }
        try { prepareAudio(oversized.getPath(),false); throw new AssertionError("unbounded source"); }
        catch(IOException expected) {}
        assert oversized.exists();
    }
}
'''
    methods = source[source.index('    private static void extractAudio('):source.index('    public static void sendRequest(')]
    java = out / 'Audio.java'
    java.write_text(harness.replace('// EXTRACT', methods), 'utf8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', out, java], check=True)
    return out


@pytest.mark.parametrize('scenario', ['empty', 'muxer', 'success'])
def test_transcription_audio_file(audio_files, tmp_path, scenario):
    subprocess.run(['java', '-ea', '-cp', audio_files, 'Audio', scenario], cwd=tmp_path, check=True)
