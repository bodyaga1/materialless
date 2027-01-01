"""Check the streaming transcription request with Android's Base64OutputStream and JSON parser."""
import sys

from java_source import java_block
from run_android_formatting import run_instrumentation, source

PACKAGE = 'app.materialless.speechtest'


def generate(out):
    helper = source('tw/nekomimi/nekogram/helpers/TranscribeHelper.java')
    method = '\n'.join([
        java_block(helper, 'private static File checkedAudioFile('),
        java_block(helper, 'private static RequestBody withAudio(String json, File wav)'),
        java_block(helper, 'private static RequestBody withAudio(String json, String field, File wav)'),
    ]).replace('okio.BufferedSink', 'Buffer')
    code = '''package app.materialless.speechtest;
import android.app.Instrumentation;
import android.os.Bundle;
import android.util.Base64;
import android.util.Base64OutputStream;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONObject;

class MediaType {}
class HttpClient { static final MediaType MEDIA_TYPE_JSON=new MediaType(); }
abstract class RequestBody {
    abstract MediaType contentType();
    abstract long contentLength();
    abstract void writeTo(Buffer sink) throws IOException;
}
class Buffer extends ByteArrayOutputStream {
    boolean closed;
    public void close(){closed=true;}
    OutputStream outputStream(){return this;}
}
public class SpeechTest extends Instrumentation {
    static final long MAX_CLOUD_AUDIO_BYTES = 32L * 1024 * 1024;
    // REQUEST
    public void onCreate(Bundle extras){start();}
    public void onStart(){
        Bundle result=new Bundle();
        try {
            int passed=0;
            for(int size:new int[]{1,2,3,32767,32768,32769,131071}){
                File wav=new File(getTargetContext().getCacheDir(),"recording.wav");
                byte[] bytes=new byte[size];new Random(size).nextBytes(bytes);
                try(FileOutputStream stream=new FileOutputStream(wav)){stream.write(bytes);}
                String prompt="Привет «звук» 🎵";
                RequestBody body=withAudio(new JSONObject().put("text",prompt).put("data","").put("format","wav").toString(),wav);
                for(int retry=0;retry<2;retry++){
                    Buffer sink=new Buffer();body.writeTo(sink);
                    if(sink.closed || sink.size()!=body.contentLength())throw new AssertionError("length "+size);
                    JSONObject decoded=new JSONObject(sink.toString("UTF-8"));
                    if(!prompt.equals(decoded.getString("text"))||!Arrays.equals(bytes,Base64.decode(decoded.getString("data"),Base64.DEFAULT)))throw new AssertionError("data "+size);
                    passed++;
                }
                wav.delete();
            }
            result.putString("stream",passed+" Android speech checks passed");finish(-1,result);
        }catch(Throwable t){result.putString("stream",android.util.Log.getStackTraceString(t));finish(0,result);}
    }
}
'''
    (out / 'SpeechTest.java').write_text(code.replace('// REQUEST', method), 'utf8')


if __name__ == '__main__':
    run_instrumentation(sys.argv[1], PACKAGE, 'SpeechTest', 'speech', generate)
