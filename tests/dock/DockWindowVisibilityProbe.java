import java.util.ArrayList;
import java.util.List;

// Model the framework's window visibility separately from an individual View's
// own visibility. The real dock methods are injected below; no Android runtime
// or actual preferences/account state is instantiated.
class WindowView {
    static final int VISIBLE=0, INVISIBLE=4, GONE=8;
    int windowVisibility=GONE, ownVisibility=VISIBLE, visibilityCallbacks;
    protected void onAttachedToWindow() {}
    protected void onDetachedFromWindow() {}
    protected void onWindowVisibilityChanged(int value) { visibilityCallbacks++; }
    int getWindowVisibility() { return windowVisibility; }
    int getVisibility() { return ownVisibility; }
    void window(int value) {
        windowVisibility=value;
        onWindowVisibilityChanged(value);
    }
}

public class DockWindowVisibilityProbe extends WindowView {
    static final int NONE=-1;
    static final String TAG="dock-probe";
    boolean attached, tickWindowVisible;
    int gen, attempt, tickN, syncCalls, badgeCalls, layoutChecks, builds;
    Object actionToken, requestKey, requestOrigin, pressedDockButton, thumbnail, resourcesProvider;
    String settingsSig="initial", layoutSig="initial";
    List<Object> slots=List.of(new Object());
    FloatingDockStyle.Colors colors=new FloatingDockStyle.Colors(), colorPending;
    final Runnable tickRunnable=this::tick, buildRunnable=()->{}, settingsListener=()->{};

    static class AndroidUtilities {
        static class Entry { final Runnable task; final long due; Entry(Runnable r,long t){task=r;due=t;} }
        static final ArrayList<Entry> queue=new ArrayList<>();
        static long now;
        static int posts;
        static void cancelRunOnUIThread(Runnable r){queue.removeIf(e->e.task==r);}
        static void runOnUIThread(Runnable r,long delay){queue.add(new Entry(r,now+delay));posts++;}
        static void advance(long duration){
            long target=now+duration;
            while(true){
                Entry next=null;
                for(Entry e:queue)if(e.due<=target&&(next==null||e.due<next.due))next=e;
                if(next==null)break;
                queue.remove(next);now=next.due;next.task.run();
            }
            now=target;
        }
        static long nextDelay(){return queue.isEmpty()?-1:queue.get(0).due-now;}
    }
    static class FloatingDockConfig {
        static String value="initial";
        static int signatures;
        static String signature(){signatures++;return value;}
        static void addChangeListener(Runnable r){}
        static void removeChangeListener(Runnable r){}
    }
    static class FloatingDockStyle {
        static int palettes;
        static class Colors { public boolean equals(Object other){return other instanceof Colors;} }
        static Colors compute(Object p){palettes++;return new Colors();}
    }
    static class ViewGroup {int getWidth(){return 320;}}
    static class Log {static void w(String t,String m,Throwable e){throw new AssertionError(e);}}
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
    Object getParent(){return new ViewGroup();}
    String layoutSignature(ViewGroup c){layoutChecks++;return layoutSig;}
    void applyColors(FloatingDockStyle.Colors c){}
    void dismissPopup(){}
    boolean build(){builds++;settingsSig=FloatingDockConfig.value;return true;}
    // ACTUAL

    static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);}
    void attach(int visibility){windowVisibility=visibility;onAttachedToWindow();}
    void onePending(long delay){check(AndroidUtilities.queue.size()==1 && AndroidUtilities.nextDelay()==delay,
            "expected one callback at +"+delay+", got count="+AndroidUtilities.queue.size()+", delay="+AndroidUtilities.nextDelay());}
    void noPending(){check(AndroidUtilities.queue.isEmpty(),"hidden/detached dock still schedules maintenance");}
    void noWork(){check(tickN==0 && syncCalls==0 && badgeCalls==0 && layoutChecks==0 &&
            FloatingDockConfig.signatures==0 && FloatingDockStyle.palettes==0,"invisible dock performed periodic work");}

    public static void main(String[] args) {
        DockWindowVisibilityProbe p=new DockWindowVisibilityProbe();
        switch(args[0]){
            case "attached-hidden":
                p.attach(VISIBLE);p.onePending(500);
                p.window(INVISIBLE);
                AndroidUtilities.advance(60_000);p.noWork();p.noPending();
                check(p.visibilityCallbacks==1,"super window callback not called once");
                break;
            case "initial-hidden":
                // A visibility notification before attach must not start a timer.
                p.window(INVISIBLE);p.noPending();p.attach(INVISIBLE);
                AndroidUtilities.advance(60_000);p.noWork();p.noPending();
                p.window(VISIBLE);p.onePending(0);AndroidUtilities.advance(0);
                check(p.syncCalls==1,"first visibility did not immediately sync");p.onePending(500);
                break;
            case "resume-reconcile":
                p.attach(VISIBLE);AndroidUtilities.advance(500);
                check(p.syncCalls==1 && p.layoutChecks==1,"initial sync missing");
                p.window(INVISIBLE);FloatingDockConfig.value="changed";
                AndroidUtilities.advance(60_000);
                check(p.syncCalls==1 && p.builds==0,"hidden maintenance reconciled prematurely");
                p.window(VISIBLE);p.onePending(0);int posted=AndroidUtilities.posts;
                p.window(VISIBLE);check(AndroidUtilities.posts==posted,"repeated visible callback rescheduled tick");
                AndroidUtilities.advance(0);
                check(p.syncCalls==2 && p.badgeCalls==2 && p.builds==1 && p.settingsSig.equals("changed"),"resume lost config reconciliation");
                p.onePending(500);posted=AndroidUtilities.posts;p.window(VISIBLE);
                check(AndroidUtilities.posts==posted,"settled visible callback restarted maintenance");
                AndroidUtilities.advance(500);
                check(p.syncCalls==3 && p.builds==1 && p.layoutChecks==2,"normal cadence/layout reconciliation changed");
                break;
            case "own-gone":
                p.attach(VISIBLE);p.ownVisibility=GONE;
                AndroidUtilities.advance(1000);
                check(p.syncCalls==2,"dock's own GONE incorrectly disabled stock mirroring");
                p.onePending(500);break;
            case "detach-reattach":
                p.attach(VISIBLE);AndroidUtilities.advance(500);p.onDetachedFromWindow();p.noPending();
                p.window(VISIBLE);p.tickRunnable.run();p.noPending();
                check(p.syncCalls==1,"detached callback ran work");
                p.attach(INVISIBLE);AndroidUtilities.advance(1000);p.noPending();
                p.window(VISIBLE);p.onePending(0);AndroidUtilities.advance(0);
                check(p.syncCalls==2,"reattach did not resume exactly once");p.onePending(500);
                p.onDetachedFromWindow();p.noPending();break;
            case "thumbnail":
                p.thumbnail=new Object();p.attach(VISIBLE);p.noPending();
                p.window(INVISIBLE);p.window(VISIBLE);AndroidUtilities.advance(1000);
                p.tickRunnable.run();p.noWork();p.noPending();break;
            case "stale-callback":
                p.attach(VISIBLE);p.onePending(500);
                // Model a stale dispatch after the native window state changed,
                // before the visibility callback arrives; source guards at entry.
                p.windowVisibility=INVISIBLE;AndroidUtilities.advance(500);p.noWork();p.noPending();
                p.window(INVISIBLE);p.tickRunnable.run();p.noWork();p.noPending();
                p.window(VISIBLE);p.onePending(0);AndroidUtilities.advance(0);
                check(p.tickN==1,"stale work blocked real resume");p.onePending(500);break;
            default: throw new AssertionError(args[0]);
        }
    }
}
