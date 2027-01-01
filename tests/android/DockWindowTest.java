import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

class ApplicationLoader { static Handler applicationHandler; }
class AndroidUtilities { // EXTRACT_HANDLER
}
class Log {
    static int errors;
    static void w(String tag,String message,Throwable error) { errors++; android.util.Log.w(tag,message,error); }
}
class FloatingDockConfig {
    static String value="initial";
    static int signatures;
    static String signature(){ signatures++; return value; }
    static void addChangeListener(Runnable ignored){}
    static void removeChangeListener(Runnable ignored){}
}
class FloatingDockStyle {
    static int palettes;
    static class Colors { public boolean equals(Object other){ return other instanceof Colors; } }
    static Colors compute(Object ignored){ palettes++; return new Colors(); }
}
class ProbeDock extends LinearLayout {
    static final int NONE=-1;
    static final String TAG="dock-window-probe";
    boolean attached,tickWindowVisible;
    int gen,attempt,tickN,syncCalls,badgeCalls,layoutChecks,builds;
    Object actionToken,requestKey,requestOrigin,pressedDockButton,thumbnail,resourcesProvider;
    String settingsSig="initial",layoutSig="initial";
    List<Object> slots=List.of(new Object());
    FloatingDockStyle.Colors colors=new FloatingDockStyle.Colors(),colorPending;
    final Runnable tickRunnable=this::tick,buildRunnable=()->{},settingsListener=()->{};
    ProbeDock(Context c){ super(c); }
    // Deliberately isolate periodic work; no real dock stock bar, observers or settings.
    void scheduleBuild(long delay){}
    void buildLater(){throw new AssertionError("unexpected empty slots");}
    void ensureObserver(){}
    void removeObserver(){}
    void restoreAllFabs(){}
    void cancelAnimators(){}
    void refreshFabSources(){}
    void sync(){syncCalls++;}
    void syncBadges(){badgeCalls++;}
    String navigationSelection(){return "home";}
    int stockSelTarget(String s){return NONE;}
    void refreshSelection(boolean f,int t,boolean p){}
    float stockSearchTarget(String s){return Float.NaN;}
    void setSearchVisible(boolean a,boolean b){}
    String layoutSignature(ViewGroup c){layoutChecks++;return layoutSig;}
    void applyColors(FloatingDockStyle.Colors c){}
    void dismissPopup(){}
    boolean build(){builds++;settingsSig=FloatingDockConfig.value;return true;}
    // EXTRACT_DOCK
}

public class DockWindowTest extends Instrumentation {
    static class Dispatch {
        final long due,start,end;
        Dispatch(long d,long s,long e){due=d;start=s;end=e;}
    }
    static class ProbeHandler extends Handler {
        Runnable watched;
        final ArrayList<Dispatch> calls=new ArrayList<>();
        ProbeHandler(){super(Looper.getMainLooper());}
        @Override public void dispatchMessage(Message message){
            boolean tracked=message.getCallback()==watched && watched!=null;
            long due=message.getWhen(), start=SystemClock.uptimeMillis();
            try{super.dispatchMessage(message);}
            finally{if(tracked)calls.add(new Dispatch(due,start,SystemClock.uptimeMillis()));}
        }
        boolean pending(){return watched!=null&&hasCallbacks(watched);}
    }
    static class Visibility {
        final int value,previous;
        final boolean attached;
        final long start,end;
        Visibility(int v,int p,boolean a,long s,long e){value=v;previous=p;attached=a;start=s;end=e;}
    }
    static class ObservedDock extends ProbeDock {
        final ArrayList<Visibility> events=new ArrayList<>();
        int lastSignal=-1;
        ObservedDock(Context c){super(c);}
        @Override protected void onWindowVisibilityChanged(int value){
            long start=SystemClock.uptimeMillis(); int previous=lastSignal;
            super.onWindowVisibilityChanged(value);
            lastSignal=value;
            if(events!=null)events.add(new Visibility(value,previous,isAttachedToWindow(),start,SystemClock.uptimeMillis()));
        }
    }
    public static class Host extends Activity {
        FrameLayout root;
        int stops;
        @Override public void onCreate(Bundle b){super.onCreate(b);root=new FrameLayout(this);root.setBackgroundColor(0xfffafafa);setContentView(root);}
        @Override protected void onStop(){super.onStop();stops++;}
    }
    public static class Cover extends Activity {
        static Cover current;
        @Override public void onCreate(Bundle b){super.onCreate(b);current=this;View v=new View(this);v.setBackgroundColor(0xff222222);setContentView(v);}
        @Override protected void onDestroy(){if(current==this)current=null;super.onDestroy();}
    }
    final ArrayList<String> failures=new ArrayList<>();
    int passed;
    Host host;
    ObservedDock dock;
    ProbeHandler handler;
    void check(boolean yes,String label){if(yes)passed++;else failures.add(label);}
    void ui(Runnable r){
        AtomicReference<Throwable> error=new AtomicReference<>();
        runOnMainSync(()->{try{r.run();}catch(Throwable e){error.set(e);}});
        if(error.get()!=null)throw new AssertionError(error.get());
    }
    void await(String tag,BooleanSupplier condition){
        long deadline=SystemClock.uptimeMillis()+8000;
        while(SystemClock.uptimeMillis()<deadline){
            AtomicBoolean ok=new AtomicBoolean();ui(()->ok.set(condition.getAsBoolean()));
            if(ok.get()){passed++;return;}
            SystemClock.sleep(25);
        }
        throw new AssertionError("Native transition not established: "+tag);
    }
    String work(){return handler.calls.size()+":"+dock.tickN+":"+dock.syncCalls+":"+dock.badgeCalls+":"+dock.layoutChecks+":"+dock.builds+":"+FloatingDockConfig.signatures+":"+FloatingDockStyle.palettes+":"+Log.errors;}
    void cadence(int from,int end,String tag){
        check(end-from>=2,tag+" enough observed dispatches");
        for(int i=from+1;i<end;i++){
            Dispatch prev=handler.calls.get(i-1), next=handler.calls.get(i);
            check(next.due>=prev.start+500 && next.due<=prev.end+500,tag+" actual scheduled deadline "+i+" due="+next.due+" prev="+prev.start+":"+prev.end);
        }
    }
    void runTest(){
        ui(()->{handler=new ProbeHandler();ApplicationLoader.applicationHandler=handler;});
        host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        ui(()->{dock=new ObservedDock(host);handler.watched=dock.tickRunnable;host.root.addView(dock,new FrameLayout.LayoutParams(-1,100));});
        await("attached visible host",()->dock.isAttachedToWindow()&&dock.getWindowVisibility()==View.VISIBLE&&handler.calls.size()>=2);
        ui(()->{check(handler.pending(),"initial periodic message pending");cadence(0,handler.calls.size(),"visible");});
        // Explicit same-package, non-exported, opaque cover; no external intent.
        ui(()->host.startActivity(new Intent(host,Cover.class)));
        await("covered host still attached but invisible",()->Cover.current!=null&&host.stops>0&&dock.isAttachedToWindow()&&dock.getWindowVisibility()!=View.VISIBLE);
        AtomicReference<String> hiddenState=new AtomicReference<>();
        int[] hiddenCount=new int[1],eventIndex=new int[1];
        ui(()->{check(!handler.pending(),"hidden tick canceled");hiddenState.set(work());hiddenCount[0]=handler.calls.size();eventIndex[0]=dock.events.size();FloatingDockConfig.value="changed";});
        SystemClock.sleep(1350);
        ui(()->{check(dock.isAttachedToWindow()&&dock.getWindowVisibility()!=View.VISIBLE,"still actually hidden");check(hiddenState.get().equals(work()),"hidden >1.2s zero periodic dispatch/work");check(!handler.pending(),"hidden no periodic message");});
        ui(()->Cover.current.finish());
        await("native resumed visibility and two ticks",()->dock.isAttachedToWindow()&&dock.getWindowVisibility()==View.VISIBLE&&handler.calls.size()>=hiddenCount[0]+2);
        ui(()->{
            Visibility resumed=null;
            for(int i=eventIndex[0];i<dock.events.size();i++){
                Visibility event=dock.events.get(i);
                if(event.attached&&event.value==View.VISIBLE&&event.previous!=View.VISIBLE){resumed=event;break;}
            }
            check(resumed!=null,"actual resume window callback");
            Dispatch first=handler.calls.get(hiddenCount[0]);
            check(resumed!=null&&first.due>=resumed.start&&first.due<=resumed.end,"resume scheduled exactly during native callback");
            cadence(hiddenCount[0],handler.calls.size(),"resumed");
            check(dock.builds==1&&dock.settingsSig.equals("changed"),"one deferred config reconciliation");
            check(handler.pending(),"resumed periodic message pending");
        });
        int[] goneCount=new int[1],goneSync=new int[1];
        ui(()->{dock.setVisibility(View.GONE);goneCount[0]=handler.calls.size();goneSync[0]=dock.syncCalls;check(dock.getWindowVisibility()==View.VISIBLE&&dock.isAttachedToWindow(),"own GONE leaves native window visible");});
        await("own GONE periodic cadence",()->dock.isAttachedToWindow()&&dock.getWindowVisibility()==View.VISIBLE&&handler.calls.size()>=goneCount[0]+2);
        ui(()->{
            check(dock.getVisibility()==View.GONE&&dock.syncCalls-goneSync[0]==handler.calls.size()-goneCount[0],"own GONE still syncs each real dispatch");
            cadence(Math.max(0,goneCount[0]-1),handler.calls.size(),"own GONE");
            host.root.removeView(dock);check(!dock.isAttachedToWindow()&&!handler.pending(),"native detach canceled message");
        });
        AtomicReference<String> detachedState=new AtomicReference<>();ui(()->detachedState.set(work()));
        SystemClock.sleep(1350);
        ui(()->{check(detachedState.get().equals(work())&&!handler.pending(),"detached >1.2s no periodic dispatch/work");check(Log.errors==0&&dock.syncCalls==dock.tickN&&dock.badgeCalls==dock.tickN,"no swallowed tick errors; work counts exact");});
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Bundle report=new Bundle();Throwable error=null;
        try{runTest();if(!failures.isEmpty())throw new AssertionError(failures.toString());}
        catch(Throwable e){error=e;}
        finally{try{ui(()->{if(Cover.current!=null)Cover.current.finish();if(host!=null)host.finish();});}catch(Throwable e){if(error==null)error=e;}}
        report.putString("stream",error==null?passed+" Android dock window checks passed":android.util.Log.getStackTraceString(error));
        finish(error==null?-1:0,report);
    }
}
