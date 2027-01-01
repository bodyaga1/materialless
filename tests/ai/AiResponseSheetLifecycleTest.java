import java.util.*;

class BottomSheetStub {int dismissals;public void dismiss(){dismissals++;}}

public class AiResponseSheetLifecycleTest extends BottomSheetStub {
    interface GenerationCallback {
        void onChunk(String chunk);
        void onResponse(String response);
        void onError(int code, String message);
        default void onThinking() {}
        default void onReasoning(String chunk) {}
    }
    interface Callback<T> {void run(T value);}
    static final class TextUtils {static boolean isEmpty(CharSequence value){return value==null||value.length()==0;}}
    static final class Theme {static final int key_text_RedRegular=1;}
    static final class AndroidUtilities {static void cancelRunOnUIThread(Runnable runnable){} static void runOnUIThread(Runnable runnable,long delay){runnable.run();}}
    static final class Utilities {static final Queue globalQueue=new Queue(); static final class Queue {void postRunnable(Runnable runnable){runnable.run();}}}
    static final class SystemClock {static long elapsedRealtime(){return 1000;}}
    static final class Client {int canceled;void cancel(String requestId){canceled++;}}
    static final class R {static final class string {static final int OEAiFailed=1, OEAiInsert=2, Close=3;}}
    static final class Message {
        final String role,content; Message(String role,String content){this.role=role;this.content=content;}
    }
    static final class AiConfig {
        static final ArrayList<Message> history=new ArrayList<>();
        static class HistoryScope {}
        static boolean getSaveHistory(HistoryScope scope){return true;}
        static ArrayList<Message> getConversationHistory(HistoryScope scope){return history;}
        static void saveConversationHistory(HistoryScope scope, ArrayList<Message> value){ArrayList<Message> copy=new ArrayList<>(value);history.clear();history.addAll(copy);}
    }
    static final class AiController {
        static final class Service {String getShortModel(){return "model";}}
        static Service getSelected(){return new Service();}
    }
    static final class View {
        static final int GONE=8, VISIBLE=0;
        int getScrollY(){return 0;}
        void post(Runnable action){action.run();}
        void scrollTo(int x, int y){}
        int visibility; CharSequence text;
        void setVisibility(int value){visibility=value;}
        void setText(CharSequence value){text=value;}
        void setTextColor(int value){}
        void setText(CharSequence value,boolean animate){text=value;}
    }
    StringBuilder answer=new StringBuilder();
    static final String CURSOR="▏";
    boolean finished,failed,dismissed,useHistory=true,cursorVisible=true;
    static final long ANSWER_RENDER_PERIOD=50;
    long answerRendered;boolean answerRenderPending;
    Runnable answerRender=()->{answerRenderPending=false;renderAnswer();};
    // PRODUCTION_RENDER
    // PRODUCTION_SCHEDULE
    String prompt="prompt";
    AiConfig.HistoryScope historyScope=new AiConfig.HistoryScope();
    Client client=new Client();
    String requestId="request";
    Runnable cursorTick=()->{};
    View loadingView=new View(),answerView=new View(),statusView=new View();
    View scrollView=new View(),copyButton=new View(),primaryButton=new View();
    boolean allowInsert=true;
    Callback<String> onInsert;
    StringBuilder reasoning=new StringBuilder();
    Callback<String> onComplete;
    GenerationCallback callback=// PRODUCTION_CALLBACK;
    int inserted;

    int getThemedColor(int key){return key;}
    String getString(int id){return "failed";}
    void collapseReasoning(){}
    void appendReasoning(String value){reasoning.append(value);}
    void showReasoningTail(){}
    void buildAnswer(String text){answerView.setText(text);}
    CharSequence display(){return answer.toString();}
    // PRODUCTION_PRIMARY
    // PRODUCTION_FINISH
    @Override
    // PRODUCTION_DISMISS

    static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    void reset(){answer.setLength(0);finished=false;failed=false;AiConfig.history.clear();inserted=0;}
    void assertStaleIgnored(){
        check(finished,"The sheet still accepts callbacks");
        callback.onChunk("stale"); callback.onReasoning("thought"); callback.onResponse("late"); callback.onError(500,"late");
        check(reasoning.length()==0,"A stale callback revealed reasoning");
        check(answer.length()==0,"A stale callback changed the answer");
        check(AiConfig.history.isEmpty(),"A stale callback changed history");
        check(!failed,"A stale error changed the closed sheet");
        check(inserted==0,"A stale callback completed the closed sheet");
    }
    void success(){
        reset(); onComplete=value->inserted++;
        callback.onChunk("answer"); callback.onResponse("answer");
        check(answer.toString().equals("answer"),"Successful response was not rendered");
        check(AiConfig.history.size()==2,"Successful response was not saved once");
        check(inserted==1,"Successful response did not complete once");
        check(finished,"Successful response did not finish the sheet");
    }
    void stopped(){
        reset(); onComplete=value->inserted++;
        onPrimaryClick();
        assertStaleIgnored();
        check(client.canceled==1 && dismissals==0,"Stop must cancel without closing the sheet");
    }
    void dismissed(){
        reset(); onComplete=value->inserted++;
        dismiss();
        assertStaleIgnored();
        check(client.canceled==1 && dismissals==1,"Dismiss must close and cancel the request");
    }
    void stoppedAfterPartial(){
        reset();onComplete=value->inserted++;
        List<String> pasted=new ArrayList<>();
        onInsert=pasted::add;
        callback.onChunk("partial");onPrimaryClick();callback.onChunk("stale");callback.onResponse("late");
        check(answer.toString().equals("partial"),"Stop discarded or extended the partial answer");
        check(AiConfig.history.isEmpty()&&inserted==0,"Stop persisted or completed the partial answer");
        check(pasted.isEmpty() && dismissals==0,"Stop inserted a draft automatically");
        onPrimaryClick();
        check(pasted.equals(List.of("partial")) && dismissals==1,"Insert did not use the stopped answer");
    }
    void errorThenResponse(){
        reset(); onComplete=value->inserted++;
        callback.onError(500,"failed"); callback.onResponse("late");
        check(failed,"Error was not recorded"); check(inserted==0,"Error path completed as success");
        check(AiConfig.history.isEmpty(),"Error path saved a response");
    }
    public static void main(String[] args){
        AiResponseSheetLifecycleTest test=new AiResponseSheetLifecycleTest();
        switch(args[0]){
            case "success":test.success();break;
            case "stopped":test.stopped();break;
            case "dismissed":test.dismissed();break;
            case "stopped-partial":test.stoppedAfterPartial();break;
            case "error-then-response":test.errorThenResponse();break;
            default:throw new IllegalArgumentException(args[0]);
        }
    }
}
