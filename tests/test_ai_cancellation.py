"""Execute the production AI Client against a deterministic fake transport."""
import os
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"


@pytest.fixture(scope="module")
def ai_classes(tmp_path_factory):
    if not shutil.which("javac"):
        pytest.skip("JDK required")
    cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2/files-2.1"
    json_jars = sorted((cache / "org.json/json").glob("*/*/json-*.jar"))
    if not json_jars:
        pytest.skip("org.json from the project Gradle cache required")
    output = tmp_path_factory.mktemp("ai-cancellation")
    stubs = {
        "android/text/TextUtils.java": """
package android.text;
public final class TextUtils {
    public static boolean isEmpty(CharSequence value){return value==null||value.length()==0;}
    public static boolean equals(CharSequence a,CharSequence b){return a==null?b==null:a.equals(b);}
}
""",
        "android/util/Base64.java": """
package android.util;
public final class Base64 {
    public static final int NO_WRAP=2;
    public static String encodeToString(byte[] data,int flags){return java.util.Base64.getEncoder().encodeToString(data);}
}
""",
        "android/graphics/Bitmap.java": """
package android.graphics;
import java.io.OutputStream;
public class Bitmap {
    public enum CompressFormat { JPEG }
    public boolean compress(CompressFormat format,int quality,OutputStream out){return true;}
    public void recycle(){}
}
""",
        "android/graphics/BitmapFactory.java": """
package android.graphics;
public final class BitmapFactory {
    public static class Options {public boolean inJustDecodeBounds;public int outWidth;public int outHeight;public int inSampleSize;}
    public static Bitmap decodeFile(String path,Options options){return null;}
}
""",
        "org/telegram/messenger/ApplicationLoader.java": """
package org.telegram.messenger;
import java.io.File;
public final class ApplicationLoader {
    public static final ApplicationLoader applicationContext = new ApplicationLoader();
    private final File cache;
    private ApplicationLoader() {
        try { cache = java.nio.file.Files.createTempDirectory("ai-model-cache").toFile(); }
        catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }
    public File getCacheDir(){return cache;}
}
""",
        "org/telegram/messenger/AndroidUtilities.java": """
package org.telegram.messenger;
public final class AndroidUtilities {
    public static final java.util.ArrayDeque<Runnable> ui=new java.util.ArrayDeque<>();
    public static void runOnUIThread(Runnable action){ui.add(action);}
    public static void drainUI(){while(!ui.isEmpty())ui.remove().run();}
}
""",
        "org/telegram/messenger/UserConfig.java": """
package org.telegram.messenger;
public class UserConfig {
    public static int selectedAccount = 0;
    private static final UserConfig[] users = {new UserConfig(101), new UserConfig(202)};
    public static final class AccountSession { public final long userId; AccountSession(long id){userId=id;} }
    private AccountSession session;
    private UserConfig(long id){session=new AccountSession(id);}
    public static UserConfig getInstance(int account){return users[account];}
    public AccountSession getAccountSession(){return session;}
    public boolean matchesAccountSession(AccountSession expected){return expected==session;}
    public void renew(){session=new AccountSession(session.userId);}
}
""",
        "org/telegram/messenger/FileLog.java": """
package org.telegram.messenger;
public final class FileLog {
    public static void e(String value){}
    public static void e(Exception value){}
    public static void e(String value,Exception error){}
}
""",
        "org/telegram/messenger/Utilities.java": """
package org.telegram.messenger;
public final class Utilities {
    public static final Queue globalQueue=new Queue();
    public interface Callback<T>{void run(T value);}
    public interface Callback2<A,B>{void run(A first,B second);}
    public static final class Queue {
        private final java.util.ArrayDeque<Runnable> tasks=new java.util.ArrayDeque<>();
        public synchronized void postRunnable(Runnable task){tasks.add(task);}
        public synchronized int size(){return tasks.size();}
        public void drain(){for(;;){Runnable task; synchronized(this){if(tasks.isEmpty())return;task=tasks.remove();}task.run();}}
        public synchronized void clear(){tasks.clear();}
    }
}
""",
        "app/exteraless/ai/data/Message.java": """
package app.exteraless.ai.data;
public final class Message {
    private final String role,content; private final byte[] image; private final String mime;
    public Message(String role,String content){this(role,content,null,null);}
    public Message(String role,String content,byte[] image,String mime){this.role=role;this.content=content;this.image=image;this.mime=mime;}
    public String role(){return role;} public String content(){return content;}
    public byte[] getImageData(){return image;} public String getMimeType(){return mime;}
}
""",
        "app/exteraless/ai/data/Role.java": """
package app.exteraless.ai.data;
public class Role {
    private final String name,prompt;
    public Role(String name,String prompt){this.name=name;this.prompt=prompt;}
    public String getName(){return name;} public String getPrompt(){return prompt;}
}
""",
        "app/exteraless/ai/data/Service.java": """
package app.exteraless.ai.data;
public class Service {
    public static final int REASONING_LOW=1,REASONING_HIGH=3;
    private final String url,model,key;
    public Service(String url,String model,String key){this.url=url;this.model=model;this.key=key;}
    public String getUrl(){return url;} public String getModel(){return model;} public String getKey(){return key;}
    public int getReasoningEffort(){return 0;}
    public static String normalizeUrl(String value){return value;}
    public Service copy(){return new Service(url,model,key);}
    public Service snapshot(){return copy();}
}
""",
        "app/exteraless/ai/data/Suggestions.java": """
package app.exteraless.ai.data;
public enum Suggestions {
    ASSISTANT(new Role("assistant",""));
    private final Role role; Suggestions(Role role){this.role=role;}
    public Role getRole(){return role;}
}
""",
        "app/exteraless/ai/AiConfig.java": """
package app.exteraless.ai;
import java.util.*; import app.exteraless.ai.data.*;
public final class AiConfig {
    public static Service service=new Service("http://ai.test","model","key");
    public static boolean streaming; public static final ArrayList<Message> history=new ArrayList<>();
    public static Service getSelectedService(){return service;}
    public static String getSelectedRole(){return "assistant";}
    public static ArrayList<Role> getRoles(){return new ArrayList<>();}
    public static boolean getResponseStreaming(){return streaming;}
    public static class HistoryScope {}
    public static HistoryScope historyScope(int account,Service service){return new HistoryScope();}
    public static boolean getSaveHistory(HistoryScope scope){return true;}
    public static ArrayList<Message> getConversationHistory(HistoryScope scope){return history;}
    public static void saveConversationHistory(HistoryScope scope,ArrayList<Message> value){history.clear();history.addAll(value);}
    public static int getTemperature(){return 10;}
}
""",
        "app/exteraless/ai/AiController.java": """
package app.exteraless.ai;
import app.exteraless.ai.data.Role;
public final class AiController {
    public static Role getSelectedRole() {return new Role("assistant", "");}
}
""",
        "tw/nekomimi/nekogram/utils/HttpClient.java": """
package tw.nekomimi.nekogram.utils;
import okhttp3.OkHttpClient;
public final class HttpClient {
    public static final HttpClient INSTANCE=new HttpClient();
    public OkHttpClient getInstance(){return new OkHttpClient();}
}
""",
        "okhttp3/MediaType.java": """
package okhttp3;
public final class MediaType {public static MediaType parse(String value){return new MediaType();}}
""",
        "okhttp3/RequestBody.java": """
package okhttp3;
public class RequestBody {public static RequestBody create(String value,MediaType type){return new RequestBody();}}
""",
        "okhttp3/Request.java": """
package okhttp3;
public class Request {
    public String url;
    public static class Builder {
        private String url;
        public Builder url(String value){url=value;return this;} public Builder get(){return this;}
        public Builder addHeader(String key,String value){return this;}
        public Builder post(RequestBody body){return this;} public Request build(){Request r=new Request();r.url=url;return r;}
    }
}
""",
        "okhttp3/Callback.java": """
package okhttp3;
import java.io.IOException;
public interface Callback {void onFailure(Call call,IOException error);void onResponse(Call call,Response response)throws IOException;}
""",
        "okhttp3/ResponseBody.java": """
package okhttp3;
import java.io.IOException; import okio.BufferedSource;
public class ResponseBody implements AutoCloseable {
    private final String value; private final BufferedSource source;
    public ResponseBody(String value){this.value=value;this.source=null;}
    public ResponseBody(BufferedSource source){this.value="";this.source=source;}
    public String string(){return value;} public BufferedSource source(){return source;}
    public void close()throws IOException{}
}
""",
        "okhttp3/Response.java": """
package okhttp3;
import java.io.IOException;
public class Response implements AutoCloseable {
    private final int code; private final ResponseBody body;
    public Response(int code,String value){this(code,new ResponseBody(value));}
    public Response(int code,ResponseBody body){this.code=code;this.body=body;}
    public boolean isSuccessful(){return code>=200&&code<300;} public int code(){return code;}
    public ResponseBody body(){return body;} public void close()throws IOException{body.close();}
}
""",
        "okhttp3/Call.java": """
package okhttp3;
import java.io.IOException;
public class Call {
    final Callback callback; private volatile boolean canceled;
    Call(Callback callback){this.callback=callback;}
    public void enqueue(Callback callback){FakeNetwork.attach(this,callback);}
    public Response execute()throws IOException{return FakeNetwork.execute(this);}
    public void cancel(){canceled=true;FakeNetwork.cancel(this);}
    public boolean isCanceled(){return canceled;}
}
""",
        "okhttp3/OkHttpClient.java": """
package okhttp3;
import java.util.concurrent.TimeUnit;
public class OkHttpClient {
    public Builder newBuilder(){return new Builder();}
    public Call newCall(Request request){FakeNetwork.lastUrl=request.url;return new Call(null);}
    public static class Builder {
        public Builder followRedirects(boolean value){return this;}
        public Builder followSslRedirects(boolean value){return this;}
        public Builder callTimeout(long value,TimeUnit unit){return this;} public Builder connectTimeout(long value,TimeUnit unit){return this;}
        public Builder readTimeout(long value,TimeUnit unit){return this;} public Builder writeTimeout(long value,TimeUnit unit){return this;}
        public OkHttpClient build(){return new OkHttpClient();}
    }
}
""",
        "okhttp3/FakeNetwork.java": """
package okhttp3;
import java.io.IOException; import java.util.*;
public final class FakeNetwork {
    public static String lastUrl;
    public static final List<Call> calls=Collections.synchronizedList(new ArrayList<>());
    public static volatile Thread executionThread;
    private static final Map<Call,Callback> callbacks=Collections.synchronizedMap(new HashMap<>());
    private static final Map<Call,Response> responses=Collections.synchronizedMap(new HashMap<>());
    private static final Set<Call> executing=Collections.synchronizedSet(new HashSet<>());
    public static void reset(){calls.clear();callbacks.clear();responses.clear();executing.clear();executionThread=null;}
    static void attach(Call call,Callback callback){calls.add(call);callbacks.put(call,callback);synchronized(FakeNetwork.class){FakeNetwork.class.notifyAll();}}
    static void cancel(Call call){synchronized(FakeNetwork.class){FakeNetwork.class.notifyAll();}}
    static Response execute(Call call)throws IOException{
        executionThread=Thread.currentThread();
        calls.add(call); executing.add(call); synchronized(FakeNetwork.class){FakeNetwork.class.notifyAll();}
        try {
            synchronized(FakeNetwork.class){while(!call.isCanceled()&&!responses.containsKey(call))FakeNetwork.class.wait(2000);}
            if(call.isCanceled())throw new IOException("Canceled");
            return responses.remove(call);
        } catch(InterruptedException error){throw new IOException(error);}
        finally {executing.remove(call);synchronized(FakeNetwork.class){FakeNetwork.class.notifyAll();}}
    }
    public static Call awaitCall()throws Exception{synchronized(FakeNetwork.class){long end=System.currentTimeMillis()+2000;while(calls.isEmpty()&&System.currentTimeMillis()<end)FakeNetwork.class.wait(20);if(calls.isEmpty())throw new AssertionError("request was not created");return calls.get(calls.size()-1);}}
    public static void awaitIdle()throws Exception{Thread worker=executionThread;if(worker==null)throw new AssertionError("tools worker was not started");worker.join(2000);if(worker.isAlive())throw new AssertionError("tools worker did not stop");}
    public static void deliver(Call call,Response response)throws Exception{Callback callback=callbacks.get(call);if(callback==null)throw new AssertionError("callback was not registered");callback.onResponse(call,response);}
    public static void fail(Call call){callbacks.get(call).onFailure(call,new IOException("offline"));}
    public static void answerExecute(Call call,Response response){responses.put(call,response);synchronized(FakeNetwork.class){FakeNetwork.class.notifyAll();}}
}
""",
        "okio/BufferedSource.java": """
package okio;
import java.io.IOException;
public interface BufferedSource {boolean exhausted()throws IOException;String readUtf8LineStrict(long limit)throws IOException;}
""",
        "okio/FakeBufferedSource.java": """
package okio;
import java.util.*; import java.io.IOException;
public final class FakeBufferedSource implements BufferedSource {
    private final Queue<String> lines=new ArrayDeque<>();
    public FakeBufferedSource(String... values){lines.addAll(Arrays.asList(values));}
    public boolean exhausted(){return lines.isEmpty();}
    public String readUtf8LineStrict(long limit)throws IOException{if(lines.isEmpty())throw new IOException("exhausted");String line=lines.remove();if(line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>limit)throw new IOException("line exceeds limit");return line;}
}
""",
    }
    files = []
    for name, content in stubs.items():
        path = output / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        files.append(path)
    client = JAVA / "app/exteraless/ai/network/Client.java"
    callback = JAVA / "app/exteraless/ai/network/GenerationCallback.java"
    tool = JAVA / "app/exteraless/ai/network/ToolHandler.java"
    reasoning = JAVA / "app/exteraless/ai/network/ReasoningFilter.java"
    catalog = JAVA / "app/exteraless/ai/network/ModelsCatalog.java"
    model = JAVA / "app/exteraless/ai/data/ModelInfo.java"
    subprocess.run(["javac", "-encoding", "UTF-8", "-cp", str(json_jars[-1]), "-d", str(output),
                    *files, callback, tool, reasoning, client, catalog, model], check=True)
    harness = ROOT / "tests/ai/ClientCancellationTest.java"
    picker = (JAVA / 'app/exteraless/ai/ui/AiModelPicker.java').read_text(encoding='utf-8')
    template = (ROOT / 'tests/ai/ModelsCatalogTest.java').read_text(encoding='utf-8')
    picker_test = output / 'ModelsCatalogTest.java'
    methods = ['private void load()', 'private void applyFilter()']
    picker_test.write_text(template.replace('// PICKER', '\n'.join(java_block(picker, m) for m in methods)), encoding='utf-8')
    subprocess.run(["javac", "-encoding", "UTF-8", "-cp", os.pathsep.join((str(output), str(json_jars[-1]))),
                    "-d", output, harness, picker_test], check=True)
    return os.pathsep.join((str(output), str(json_jars[-1])))


@pytest.mark.parametrize("scenario", [
    "queued-cancel", "queued-cancel-all", "late-response", "late-cancel-all", "reused-request-id",
    "queued-stream-chunk", "stream-cancel-during-read", "tools-cancel-all", "tools-late-response",
    "success-response", "success-stream", "stale-owner-before-dispatch", "stale-owner-after-response", "provider-snapshot",
])
def test_ai_cancellation_drops_queued_and_late_results(ai_classes, scenario):
    subprocess.run(["java", "-cp", ai_classes, "ClientCancellationTest", scenario], check=True)


@pytest.mark.parametrize('scenario', [
    'shared', 'shared-failure', 'retry', 'empty', 'locale', 'qualified', 'reentrant', 'cache-ui',
    'catalog-first', 'models-first', 'closed', 'duplicates', 'typed', 'manual-after-error',
])
def test_ai_model_list(ai_classes, scenario):
    subprocess.run(['java', '-ea', '-cp', ai_classes, 'ModelsCatalogTest', scenario], check=True, timeout=8)
