import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import app.exteraless.ai.data.Message;
import app.exteraless.ai.data.Service;
import app.exteraless.ai.network.Client;
import app.exteraless.ai.network.GenerationCallback;
import app.exteraless.ai.network.ToolHandler;
import okhttp3.FakeNetwork;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.FakeBufferedSource;
import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;

public class ClientCancellationTest {
    static class Events implements GenerationCallback {
        int chunks, responses, errors;
        @Override public void onChunk(String value){chunks++;}
        @Override public void onResponse(String value){responses++;}
        @Override public void onError(int code,String value){errors++;}
    }
    static Client client(){return new Client.Builder().serviceOverride(new Service("http://ai.test","model","key")).build();}
    static Client tools(){return new Client.Builder().serviceOverride(new Service("http://ai.test","model","key")).tools(new ToolHandler(){
        public JSONArray definitions(){return new JSONArray();}
        public String call(String name,JSONObject args){return "ok";}
        public String describe(String name,JSONObject args){return name;}
        public List<Message> fallback(){return Collections.emptyList();}
    }).build();}
    static void reset(){FakeNetwork.reset();Utilities.globalQueue.clear();AndroidUtilities.ui.clear();}
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    static Response answer(){return new Response(200,"{\"choices\":[{\"message\":{\"content\":\"answer\"}}]}");}
    static Response stream(){return new Response(200,new ResponseBody(new FakeBufferedSource(
            "data: {\"choices\":[{\"delta\":{\"content\":\"part\"}}]}","data: [DONE]")));}
    static void queuedCancel(){
        reset(); Client client=client(); Events events=new Events();
        String id=client.getResponse("prompt",false,false,null,events);
        check(client.isGenerating(),"Queued request was not reported as in progress");
        client.cancel(id); Utilities.globalQueue.drain(); AndroidUtilities.drainUI();
        check(FakeNetwork.calls.isEmpty(),"Canceled queued request reached the transport");
        check(events.responses==0&&events.errors==0,"Canceled queued request delivered a callback");
        check(!client.isGenerating(),"Canceled queued request remained in progress");
    }
    static void queuedCancelAll(){
        reset(); Client client=client(); Events events=new Events();
        client.getResponse("prompt",false,false,null,events); client.cancelAll();
        check(!client.isGenerating(),"cancelAll left a queued request marked in progress");
        Utilities.globalQueue.drain(); AndroidUtilities.drainUI();
        check(FakeNetwork.calls.isEmpty(),"cancelAll did not cancel a queued request");
        check(!client.isGenerating(),"Canceled queued requests became active while draining");
    }
    static void lateResponse()throws Exception{
        reset(); Client client=client(); Events events=new Events();
        String id="late"; client.generate(id,Collections.singletonList(new Message("user","prompt")),false,events);
        okhttp3.Call call=FakeNetwork.awaitCall(); FakeNetwork.deliver(call,answer());
        client.cancel(id); AndroidUtilities.drainUI();
        check(events.responses==0&&events.errors==0,"Canceled request delivered a queued response");
    }
    static void lateCancelAll()throws Exception{
        reset(); Client client=client(); Events events=new Events();
        client.generate("late-all",Collections.singletonList(new Message("user","prompt")),false,events);
        okhttp3.Call call=FakeNetwork.awaitCall(); FakeNetwork.deliver(call,answer());
        client.cancelAll(); AndroidUtilities.drainUI();
        check(events.responses==0&&events.errors==0,"cancelAll delivered a queued response");
    }
    static void reusedRequestId()throws Exception{
        reset();Client client=client();Events oldEvents=new Events(),newEvents=new Events();
        client.generate("reused",Collections.singletonList(new Message("user","old")),false,oldEvents);
        okhttp3.Call oldCall=FakeNetwork.awaitCall();
        client.generate("reused",Collections.singletonList(new Message("user","new")),false,newEvents);
        okhttp3.Call newCall=FakeNetwork.awaitCall();
        FakeNetwork.deliver(oldCall,answer());FakeNetwork.deliver(newCall,answer());AndroidUtilities.drainUI();
        check(oldEvents.responses==0&&oldEvents.errors==0,"A replaced request delivered a stale callback");
        check(newEvents.responses==1&&newEvents.errors==0,"A replacement request lost its response");
        check(!client.isGenerating(),"A completed replacement remained in progress");
    }
    static void successfulResponse()throws Exception{
        reset(); Client client=client(); Events events=new Events();
        client.generate("success",Collections.singletonList(new Message("user","prompt")),false,events);
        okhttp3.Call call=FakeNetwork.awaitCall(); FakeNetwork.deliver(call,answer()); AndroidUtilities.drainUI();
        check(events.responses==1&&events.errors==0,"A successful response was lost");
    }
    static void queuedStreamChunk()throws Exception{
        reset(); Client client=client(); Events events=new Events();
        client.generate("stream-late",Collections.singletonList(new Message("user","prompt")),true,events);
        okhttp3.Call call=FakeNetwork.awaitCall(); FakeNetwork.deliver(call,stream());
        client.cancel("stream-late"); AndroidUtilities.drainUI();
        check(events.chunks==0&&events.responses==0,"A canceled stream delivered a queued chunk or response");
    }
    static void successfulStream()throws Exception{
        reset(); Client client=client(); Events events=new Events();
        client.generate("stream-success",Collections.singletonList(new Message("user","prompt")),true,events);
        FakeNetwork.deliver(FakeNetwork.awaitCall(),stream()); AndroidUtilities.drainUI();
        check(events.chunks==1&&events.responses==1&&events.errors==0,"A successful stream was lost");
    }
    static void streamCancelDuringRead()throws Exception{
        reset();Client client=client();Events events=new Events();
        client.generate("read-cancel",Collections.singletonList(new Message("user","prompt")),true,events);
        okio.BufferedSource source=new okio.BufferedSource(){
            int read;
            public boolean exhausted()throws java.io.IOException{
                if(read==0)return false;
                client.cancel("read-cancel");throw new java.io.IOException("canceled while reading");
            }
            public String readUtf8LineStrict(long limit){read++;return "data: {\"choices\":[{\"delta\":{\"content\":\"part\"}}]}";}
        };
        FakeNetwork.deliver(FakeNetwork.awaitCall(),new Response(200,new ResponseBody(source)));
        AndroidUtilities.drainUI();
        check(events.chunks==0&&events.responses==0&&events.errors==0,"A canceled socket revived an already queued stream chunk");
    }
    static void toolsCancelAll()throws Exception{
        reset(); Client client=tools(); Events events=new Events();
        client.generate("tools",Collections.singletonList(new Message("user","prompt")),false,events);
        FakeNetwork.awaitCall(); client.cancelAll(); FakeNetwork.awaitIdle(); AndroidUtilities.drainUI();
        check(events.responses==0&&events.errors==0,"cancelAll reported a tool cancellation as an error");
    }
    static void toolsLateResponse()throws Exception{
        reset(); Client client=tools(); Events events=new Events();
        client.generate("tools-late",Collections.singletonList(new Message("user","prompt")),false,events);
        okhttp3.Call call=FakeNetwork.awaitCall(); FakeNetwork.answerExecute(call,answer()); FakeNetwork.awaitIdle();
        client.cancel("tools-late"); AndroidUtilities.drainUI();
        check(events.responses==0&&events.errors==0,"Canceled tool request delivered a queued response");
    }
    static void ownerBeforeDispatch(){
        reset(); Client client=new Client.Builder().account(0).serviceOverride(new Service("https://a.example","model","key")).build();
        Events events=new Events();
        client.getResponse("prompt",false,false,null,events);
        org.telegram.messenger.UserConfig.getInstance(0).renew();
        Utilities.globalQueue.drain(); AndroidUtilities.drainUI();
        check(FakeNetwork.calls.isEmpty(),"Stale owner reached transport");
        check(events.responses==0&&events.errors==0,"Stale owner received callback");
        check(!client.isGenerating(),"Stale owner request remains active");
    }
    static void ownerAfterResponse()throws Exception{
        reset(); Client client=new Client.Builder().account(0).serviceOverride(new Service("https://a.example","model","key")).build();
        Events events=new Events();
        client.generate("session",List.of(new Message("user","prompt")),false,events);
        FakeNetwork.deliver(FakeNetwork.awaitCall(),answer());
        org.telegram.messenger.UserConfig.getInstance(0).renew();
        AndroidUtilities.drainUI();
        check(events.responses==0&&events.errors==0,"Response delivered to replaced user");
    }
    static void providerSnapshot()throws Exception{
        reset(); app.exteraless.ai.AiConfig.service = new Service("https://a.example","model","key");
        Client client = new Client.Builder().account(0).build();
        client.getResponse("prompt",false,false,null,new Events());
        app.exteraless.ai.AiConfig.service = new Service("https://b.example","model","key");
        org.telegram.messenger.UserConfig.selectedAccount=1;
        Utilities.globalQueue.drain();
        FakeNetwork.awaitCall();
        check(FakeNetwork.lastUrl.startsWith("https://a.example/"),"Provider changed after queueing request");
    }
    public static void main(String[] args)throws Exception{
        switch(args[0]){
            case "stale-owner-before-dispatch":ownerBeforeDispatch();break;
            case "stale-owner-after-response":ownerAfterResponse();break;
            case "provider-snapshot":providerSnapshot();break;
            case "queued-cancel":queuedCancel();break;
            case "queued-cancel-all":queuedCancelAll();break;
            case "late-response":lateResponse();break;
            case "late-cancel-all":lateCancelAll();break;
            case "reused-request-id":reusedRequestId();break;
            case "queued-stream-chunk":queuedStreamChunk();break;
            case "stream-cancel-during-read":streamCancelDuringRead();break;
            case "success-response":successfulResponse();break;
            case "success-stream":successfulStream();break;
            case "tools-cancel-all":toolsCancelAll();break;
            case "tools-late-response":toolsLateResponse();break;
            default:throw new IllegalArgumentException(args[0]);
        }
    }
}
